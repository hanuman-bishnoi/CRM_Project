ALTER TABLE daily_mis_snapshots ADD COLUMN team_id bigint REFERENCES teams(id);
ALTER TABLE daily_mis_snapshots ADD COLUMN owner_id bigint REFERENCES users(id);
DROP INDEX ux_daily_mis_snapshots;
CREATE UNIQUE INDEX ux_daily_mis_snapshots ON daily_mis_snapshots
    (tenant_id, snapshot_date, COALESCE(branch_id, 0), COALESCE(team_id, 0), COALESCE(owner_id, 0));

CREATE FUNCTION protect_final_mis_snapshot() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.is_final THEN
        RAISE EXCEPTION 'Final MIS snapshots are immutable' USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER daily_mis_snapshot_final BEFORE UPDATE OR DELETE ON daily_mis_snapshots
FOR EACH ROW EXECUTE FUNCTION protect_final_mis_snapshot();

CREATE FUNCTION crm_daily_mis(p_tenant bigint, p_day date, p_zone text,
    p_branch bigint, p_team bigint, p_owner bigint) RETURNS jsonb LANGUAGE sql STABLE AS $$
WITH bounds AS (
    SELECT p_day::timestamp AT TIME ZONE p_zone AS start_at,
           (p_day + 1)::timestamp AT TIME ZONE p_zone AS end_at
), actors AS (
    SELECT id FROM users WHERE tenant_id = p_tenant
       AND (p_branch IS NULL OR branch_id = p_branch)
       AND (p_team IS NULL OR team_id = p_team)
       AND (p_owner IS NULL OR id = p_owner)
), calls AS (
    SELECT count(*) AS total, count(*) FILTER (WHERE c.status = 'CONNECTED') AS connected,
           COALESCE(sum(c.duration_sec) FILTER (WHERE c.status = 'CONNECTED'), 0) AS talk_seconds
    FROM call_logs c CROSS JOIN bounds b
    WHERE c.tenant_id = p_tenant AND c.deleted_at IS NULL
      AND c.started_at >= b.start_at AND c.started_at < b.end_at
      AND (p_branch IS NULL AND p_team IS NULL AND p_owner IS NULL OR c.user_id IN (SELECT id FROM actors))
), leads_added AS (
    SELECT count(*) AS total FROM leads l CROSS JOIN bounds b
    WHERE l.tenant_id = p_tenant AND l.deleted_at IS NULL
      AND l.created_at >= b.start_at AND l.created_at < b.end_at
      AND (p_branch IS NULL OR l.branch_id = p_branch)
      AND (p_team IS NULL OR l.team_id = p_team)
      AND (p_owner IS NULL OR l.assigned_to = p_owner)
), callbacks AS (
    SELECT count(*) FILTER (WHERE f.scheduled_at >= b.start_at AND f.scheduled_at < b.end_at
               AND f.status <> 'CANCELLED') AS due,
           count(*) FILTER (WHERE f.completed_at >= b.start_at AND f.completed_at < b.end_at
               AND f.status = 'DONE') AS completed
    FROM follow_ups f CROSS JOIN bounds b
    WHERE f.tenant_id = p_tenant AND f.deleted_at IS NULL
      AND ((f.scheduled_at >= b.start_at AND f.scheduled_at < b.end_at)
        OR (f.completed_at >= b.start_at AND f.completed_at < b.end_at))
      AND (p_branch IS NULL AND p_team IS NULL AND p_owner IS NULL OR f.assigned_to IN (SELECT id FROM actors))
), wins AS (
    SELECT count(*) AS total, COALESCE(sum(d.value), 0) AS value
    FROM deals d CROSS JOIN bounds b
    WHERE d.tenant_id = p_tenant AND d.deleted_at IS NULL AND d.status = 'WON'
      AND d.closed_at >= b.start_at AND d.closed_at < b.end_at
      AND (p_branch IS NULL OR d.branch_id = p_branch)
      AND (p_team IS NULL AND p_owner IS NULL OR d.owner_id IN (SELECT id FROM actors))
), visible_orders AS (
    SELECT * FROM orders o WHERE o.tenant_id = p_tenant AND o.deleted_at IS NULL
      AND (p_branch IS NULL OR o.branch_id = p_branch)
      AND (p_team IS NULL AND p_owner IS NULL OR o.assigned_to IN (SELECT id FROM actors))
), order_totals AS (
    SELECT count(*) AS total, COALESCE(sum(o.total) FILTER (WHERE o.status <> 'CANCELLED'), 0) AS value,
           COALESCE(sum(o.due_amount) FILTER (WHERE o.payment_status = 'COD' AND o.status <> 'CANCELLED'), 0) AS cod_pending
    FROM visible_orders o CROSS JOIN bounds b
    WHERE o.created_at >= b.start_at AND o.created_at < b.end_at
), receipts AS (
    SELECT COALESCE(sum(p.amount), 0) AS total,
           COALESCE(sum(p.amount) FILTER (WHERE p.mode = 'CASH'), 0) AS cash,
           COALESCE(sum(p.amount) FILTER (WHERE p.mode = 'UPI'), 0) AS upi,
           COALESCE(sum(p.amount) FILTER (WHERE p.mode = 'COD'), 0) AS cod
    FROM order_payments p JOIN visible_orders o ON o.id = p.order_id CROSS JOIN bounds b
    WHERE p.tenant_id = p_tenant AND p.deleted_at IS NULL AND p.status = 'RECEIVED'
      AND p.paid_at >= b.start_at AND p.paid_at < b.end_at
), shifts AS (
    SELECT count(*) FILTER (WHERE a.status IN ('PRESENT', 'LATE', 'HALF_DAY')) AS present,
           count(*) FILTER (WHERE a.status = 'ABSENT') AS absent,
           count(*) FILTER (WHERE a.status = 'LATE' OR a.is_late) AS late,
           count(*) FILTER (WHERE a.status = 'LEAVE') AS on_leave
    FROM attendance a JOIN employees e ON e.id = a.employee_id AND e.tenant_id = p_tenant
    WHERE a.tenant_id = p_tenant AND a.deleted_at IS NULL AND a.attendance_date = p_day
      AND (p_branch IS NULL OR e.branch_id = p_branch)
      AND (p_team IS NULL AND p_owner IS NULL OR e.user_id IN (SELECT id FROM actors))
), rx AS (
    SELECT count(*) AS pending
    FROM prescriptions r JOIN patients p ON p.id = r.patient_id AND p.tenant_id = p_tenant
    CROSS JOIN bounds b
    WHERE r.tenant_id = p_tenant AND r.deleted_at IS NULL AND r.created_at < b.end_at
      AND r.status IN ('UPLOADED', 'UNDER_REVIEW', 'CLARIFICATION_NEEDED')
      AND (p_branch IS NULL OR p.branch_id = p_branch)
      AND (p_team IS NULL AND p_owner IS NULL OR p.assigned_to IN (SELECT id FROM actors))
), branch_stock AS (
    SELECT m.id, m.low_stock_threshold, COALESCE(sum(batch.qty_available), 0) AS available,
           count(batch.id) FILTER (WHERE batch.expiry_date <= p_day + 90 AND batch.qty_available > 0) AS expiring
    FROM medicines m
    LEFT JOIN medicine_batches batch ON batch.tenant_id = p_tenant AND batch.medicine_id = m.id
        AND batch.status = 'ACTIVE' AND batch.deleted_at IS NULL AND batch.expiry_date > p_day
        AND (p_branch IS NULL OR EXISTS (SELECT 1 FROM warehouses w
            WHERE w.tenant_id = p_tenant AND w.id = batch.warehouse_id AND w.branch_id = p_branch))
    WHERE m.tenant_id = p_tenant AND m.deleted_at IS NULL AND m.is_active
      AND (p_branch IS NULL OR batch.id IS NOT NULL)
    GROUP BY m.id, m.low_stock_threshold
), stock_totals AS (
    SELECT count(*) FILTER (WHERE available <= low_stock_threshold) AS low_stock,
           count(*) FILTER (WHERE expiring > 0) AS near_expiry
    FROM branch_stock
)
SELECT jsonb_build_object(
    'calls', calls.total, 'connectedCalls', calls.connected,
    'connectedPercent', COALESCE(round(100.0 * calls.connected / NULLIF(calls.total, 0), 2), 0),
    'talkSeconds', calls.talk_seconds, 'newLeads', leads_added.total,
    'followUpsDue', callbacks.due, 'followUpsDone', callbacks.completed,
    'dealsWon', wins.total, 'dealsWonValue', wins.value,
    'orders', order_totals.total, 'orderValue', order_totals.value, 'codPending', order_totals.cod_pending,
    'collected', receipts.total, 'cashCollected', receipts.cash, 'upiCollected', receipts.upi,
    'codCollected', receipts.cod, 'present', shifts.present, 'absent', shifts.absent,
    'late', shifts.late, 'onLeave', shifts.on_leave, 'pendingPrescriptions', rx.pending,
    'lowStock', CASE WHEN p_team IS NULL AND p_owner IS NULL THEN stock_totals.low_stock END,
    'nearExpiry', CASE WHEN p_team IS NULL AND p_owner IS NULL THEN stock_totals.near_expiry END)
FROM calls, leads_added, callbacks, wins, order_totals, receipts, shifts, rx, stock_totals;
$$;
