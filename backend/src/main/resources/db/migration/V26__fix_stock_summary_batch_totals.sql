-- Aggregate expired batches separately so they cannot multiply active batch totals.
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
    COALESCE(MAX(expired.quantity), 0)::int                   AS qty_expired,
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
LEFT JOIN LATERAL (
    SELECT SUM(eb.qty_available) AS quantity
    FROM medicine_batches eb
    WHERE eb.tenant_id = m.tenant_id
      AND eb.medicine_id = m.id
      AND eb.deleted_at IS NULL
      AND (eb.status = 'EXPIRED' OR eb.expiry_date <= CURRENT_DATE)
) expired ON true
WHERE m.deleted_at IS NULL
GROUP BY m.tenant_id, m.id, m.sku, m.brand_name, m.generic_name, m.form, m.strength,
         m.schedule_type, m.category_id, m.mrp, m.low_stock_threshold;
