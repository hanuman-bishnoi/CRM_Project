INSERT INTO role_permissions(tenant_id, role_id, permission_id)
SELECT r.tenant_id, r.id, p.id
FROM roles r
JOIN (VALUES ('MANAGER', 'TICKET_EDIT'), ('MANAGER', 'TICKET_ESCALATE'),
             ('PHARMACIST', 'ADVERSE_EVENT_EDIT')) AS grants(role_code, permission_code)
    ON grants.role_code = r.code
JOIN permissions p ON p.code = grants.permission_code
WHERE r.is_system AND r.deleted_at IS NULL
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO system_settings(tenant_id, setting_key, setting_value, value_type, category, label, is_editable)
SELECT tenant_id, 'seq.DRUG_REGISTER_SCHEDULE_H1', MAX(entry_no)::text, 'NUMBER', 'NUMBERING',
       'Sequence for DRUG_REGISTER_SCHEDULE_H1', false
FROM controlled_drug_register
WHERE register_type = 'SCHEDULE_H1'
GROUP BY tenant_id
ON CONFLICT (tenant_id, setting_key) DO UPDATE
SET setting_value = GREATEST(system_settings.setting_value::bigint, EXCLUDED.setting_value::bigint)::text;

CREATE FUNCTION reject_adverse_event_report_removal() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Adverse event reports must be retained' USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER adverse_event_report_retention BEFORE DELETE OR TRUNCATE ON adverse_event_reports
FOR EACH STATEMENT EXECUTE FUNCTION reject_adverse_event_report_removal();
