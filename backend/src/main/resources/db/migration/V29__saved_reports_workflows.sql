ALTER TABLE saved_reports DROP CONSTRAINT ux_saved_reports_name;
CREATE UNIQUE INDEX ux_saved_reports_active_name ON saved_reports(tenant_id, owner_id, lower(name))
    WHERE deleted_at IS NULL;

INSERT INTO role_permissions(tenant_id, role_id, permission_id)
SELECT r.tenant_id, r.id, p.id FROM roles r
CROSS JOIN permissions p
WHERE r.is_system AND r.deleted_at IS NULL AND r.code IN ('MANAGER', 'TEAM_LEADER', 'BILLING')
    AND p.code IN ('SAVED_REPORT_EDIT', 'SAVED_REPORT_DELETE')
ON CONFLICT (role_id, permission_id) DO NOTHING;
