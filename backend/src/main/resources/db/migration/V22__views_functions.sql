-- =====================================================================
-- V22 : Reporting views + helper functions
--   * v_stock_summary        : medicine-wise totals across all batches
--                              and warehouses (blueprint 5.13)
--   * v_batch_expiry_buckets : batch-level 30/60/90 day expiry buckets
--   * next_invoice_sequence(): gap-free sequential invoice number per
--                              tenant + financial year (blueprint 5.13)
-- =====================================================================

CREATE OR REPLACE VIEW v_stock_summary AS
SELECT
    m.tenant_id                                               AS tenant_id,
    m.id                                                      AS medicine_id,
    m.sku                                                     AS sku,
    m.brand_name                                              AS brand_name,
    m.generic_name                                            AS generic_name,
    m.form                                                    AS form,
    m.strength                                                AS strength,
    m.schedule_type                                           AS schedule_type,
    m.category_id                                             AS category_id,
    m.mrp                                                     AS mrp,
    m.low_stock_threshold                                     AS low_stock_threshold,
    COALESCE(SUM(b.qty_available), 0)::int                    AS total_available,
    COALESCE(SUM(b.qty_reserved), 0)::int                     AS total_reserved,
    (COALESCE(SUM(b.qty_available), 0) - COALESCE(SUM(b.qty_reserved), 0))::int AS total_sellable,
    COALESCE(SUM(b.qty_available * b.purchase_rate), 0)::numeric(16,2) AS stock_value_at_cost,
    COALESCE(SUM(b.qty_available * b.mrp), 0)::numeric(16,2)  AS stock_value_at_mrp,
    COUNT(b.id) FILTER (WHERE b.qty_available > 0)::int       AS batch_count,
    MIN(b.expiry_date) FILTER (WHERE b.qty_available > 0)     AS earliest_expiry,
    COALESCE(SUM(b.qty_available) FILTER (
        WHERE b.expiry_date <= CURRENT_DATE + INTERVAL '30 days'), 0)::int AS qty_expiring_30d,
    COALESCE(SUM(b.qty_available) FILTER (
        WHERE b.expiry_date > CURRENT_DATE + INTERVAL '30 days'
          AND b.expiry_date <= CURRENT_DATE + INTERVAL '60 days'), 0)::int AS qty_expiring_60d,
    COALESCE(SUM(b.qty_available) FILTER (
        WHERE b.expiry_date > CURRENT_DATE + INTERVAL '60 days'
          AND b.expiry_date <= CURRENT_DATE + INTERVAL '90 days'), 0)::int AS qty_expiring_90d,
    COALESCE(SUM(eb.qty_available), 0)::int                   AS qty_expired,
    CASE
        WHEN COALESCE(SUM(b.qty_available), 0) = 0                        THEN 'OUT_OF_STOCK'
        WHEN COALESCE(SUM(b.qty_available), 0) <= m.low_stock_threshold   THEN 'LOW'
        ELSE 'OK'
    END                                                       AS stock_status
FROM medicines m
LEFT JOIN medicine_batches b
       ON b.medicine_id = m.id
      AND b.tenant_id   = m.tenant_id
      AND b.deleted_at  IS NULL
      AND b.status      = 'ACTIVE'
      AND b.expiry_date > CURRENT_DATE
LEFT JOIN medicine_batches eb
       ON eb.medicine_id = m.id
      AND eb.tenant_id   = m.tenant_id
      AND eb.deleted_at  IS NULL
      AND (eb.status = 'EXPIRED' OR eb.expiry_date <= CURRENT_DATE)
WHERE m.deleted_at IS NULL
GROUP BY m.tenant_id, m.id, m.sku, m.brand_name, m.generic_name, m.form, m.strength,
         m.schedule_type, m.category_id, m.mrp, m.low_stock_threshold;

COMMENT ON VIEW v_stock_summary IS
    'Medicine-wise stock roll-up across every batch and warehouse. Total must equal the sum of batch quantities.';

CREATE OR REPLACE VIEW v_batch_expiry_buckets AS
SELECT
    b.tenant_id,
    b.id                AS batch_id,
    b.medicine_id,
    m.brand_name,
    b.batch_no,
    b.warehouse_id,
    w.name              AS warehouse_name,
    b.expiry_date,
    b.qty_available,
    b.purchase_rate,
    (b.qty_available * b.purchase_rate)::numeric(16,2) AS value_at_cost,
    (b.expiry_date - CURRENT_DATE)                     AS days_to_expiry,
    CASE
        WHEN b.status = 'RECALLED'                                      THEN 'RECALLED'
        WHEN b.expiry_date <= CURRENT_DATE                              THEN 'EXPIRED'
        WHEN b.expiry_date <= CURRENT_DATE + INTERVAL '30 days'         THEN 'EXPIRY_30'
        WHEN b.expiry_date <= CURRENT_DATE + INTERVAL '60 days'         THEN 'EXPIRY_60'
        WHEN b.expiry_date <= CURRENT_DATE + INTERVAL '90 days'         THEN 'EXPIRY_90'
        ELSE 'OK'
    END                 AS bucket
FROM medicine_batches b
JOIN medicines  m ON m.id = b.medicine_id
JOIN warehouses w ON w.id = b.warehouse_id
WHERE b.deleted_at IS NULL
  AND b.qty_available > 0;

-- ---------------------------------------------------------------------
-- Gap-free invoice sequence per tenant + financial year.
-- A transaction-level advisory lock serialises concurrent invoice
-- generation, and the number is allocated inside the same transaction
-- that inserts the invoice row, so no gaps and no duplicates.
-- ---------------------------------------------------------------------
CREATE OR REPLACE FUNCTION next_invoice_sequence(p_tenant_id bigint, p_financial_year varchar)
RETURNS bigint
LANGUAGE plpgsql
AS $$
DECLARE
    v_next bigint;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended(p_tenant_id::text || ':' || p_financial_year, 0));

    SELECT COALESCE(MAX(sequence_no), 0) + 1
      INTO v_next
      FROM order_invoices
     WHERE tenant_id = p_tenant_id
       AND financial_year = p_financial_year;

    RETURN v_next;
END;
$$;

COMMENT ON FUNCTION next_invoice_sequence(bigint, varchar) IS
    'Returns the next gap-free invoice sequence number for a tenant + financial year (e.g. 26-27).';

-- ---------------------------------------------------------------------
-- Generic document-number sequence (orders, GRN, shipments, tickets...).
-- Kept in system_settings so every tenant controls its own prefixes.
-- ---------------------------------------------------------------------
CREATE OR REPLACE FUNCTION next_doc_number(p_tenant_id bigint, p_key varchar)
RETURNS bigint
LANGUAGE plpgsql
AS $$
DECLARE
    v_next bigint;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended(p_tenant_id::text || ':doc:' || p_key, 0));

    INSERT INTO system_settings (tenant_id, setting_key, setting_value, value_type, category, label, is_editable)
    VALUES (p_tenant_id, 'seq.' || p_key, '1', 'NUMBER', 'NUMBERING', 'Sequence for ' || p_key, false)
    ON CONFLICT (tenant_id, setting_key) DO UPDATE
        SET setting_value = ((system_settings.setting_value)::bigint + 1)::text,
            updated_at    = now()
    RETURNING (setting_value)::bigint INTO v_next;

    RETURN v_next;
END;
$$;
