CREATE TABLE call_script_revisions (
    tenant_id bigint NOT NULL REFERENCES tenants(id),
    script_id bigint NOT NULL REFERENCES call_scripts(id),
    version_no integer NOT NULL,
    title varchar(150) NOT NULL,
    body_html text NOT NULL,
    variables jsonb,
    compliance_note text,
    revised_at timestamptz NOT NULL,
    revised_by bigint REFERENCES users(id),
    PRIMARY KEY (tenant_id, script_id, version_no)
);

INSERT INTO call_script_revisions (tenant_id, script_id, version_no, title, body_html, variables,
                                   compliance_note, revised_at, revised_by)
SELECT tenant_id, id, version_no, title, body_html, variables, compliance_note,
       COALESCE(updated_at, created_at), COALESCE(updated_by, created_by)
FROM call_scripts;

CREATE FUNCTION save_call_script_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO call_script_revisions (tenant_id, script_id, version_no, title, body_html, variables,
                                       compliance_note, revised_at, revised_by)
    VALUES (NEW.tenant_id, NEW.id, NEW.version_no, NEW.title, NEW.body_html, NEW.variables,
            NEW.compliance_note, COALESCE(NEW.updated_at, NEW.created_at), COALESCE(NEW.updated_by, NEW.created_by))
    ON CONFLICT DO NOTHING;
    RETURN NEW;
END;
$$;

CREATE TRIGGER call_script_revisions_capture
    AFTER INSERT OR UPDATE OF version_no ON call_scripts
    FOR EACH ROW EXECUTE FUNCTION save_call_script_revision();
