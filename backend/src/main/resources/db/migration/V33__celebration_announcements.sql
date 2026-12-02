ALTER TABLE announcements
    ADD COLUMN auto_employee_id bigint REFERENCES employees(id),
    ADD COLUMN auto_event_date date,
    ADD CONSTRAINT uq_celebration_announcement UNIQUE (tenant_id, auto_source, auto_employee_id, auto_event_date);

INSERT INTO permissions (code, module, action, description)
VALUES ('CELEBRATION_EDIT', 'CELEBRATION', 'EDIT', 'Manage automatic celebration announcements')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (tenant_id, role_id, permission_id)
SELECT r.tenant_id, r.id, p.id
FROM roles r JOIN permissions p ON p.code = 'CELEBRATION_EDIT'
WHERE r.code IN ('ADMIN', 'HR') AND r.is_system AND r.deleted_at IS NULL
ON CONFLICT DO NOTHING;

INSERT INTO system_settings (tenant_id, setting_key, setting_value, value_type, category, label)
SELECT id, 'celebration.auto_announcement', 'true', 'BOOLEAN', 'HR',
       'Auto-post birthday and anniversary announcements'
FROM tenants
ON CONFLICT DO NOTHING;
