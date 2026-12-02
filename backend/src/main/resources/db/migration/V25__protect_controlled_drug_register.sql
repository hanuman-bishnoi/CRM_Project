CREATE FUNCTION reject_controlled_drug_register_change()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Controlled drug register entries are append-only'
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER controlled_drug_register_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON controlled_drug_register
    FOR EACH STATEMENT
    EXECUTE FUNCTION reject_controlled_drug_register_change();

COMMENT ON TABLE controlled_drug_register IS 'Statutory Schedule H1 / controlled drug register. Append-only.';
