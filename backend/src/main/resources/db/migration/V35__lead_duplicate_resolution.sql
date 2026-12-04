ALTER TABLE leads
    ADD COLUMN duplicate_kept boolean NOT NULL DEFAULT false,
    ADD COLUMN merged_into_id bigint REFERENCES leads(id),
    ADD CONSTRAINT ck_leads_not_merged_into_self CHECK (merged_into_id IS DISTINCT FROM id);

DROP INDEX ux_leads_tenant_phone_live;
CREATE UNIQUE INDEX ux_leads_tenant_phone_live ON leads(tenant_id, phone)
    WHERE deleted_at IS NULL AND NOT duplicate_kept;
CREATE INDEX ix_leads_alt_phone_live ON leads(tenant_id, alt_phone)
    WHERE deleted_at IS NULL AND alt_phone IS NOT NULL;
CREATE INDEX ix_leads_lower_email_live ON leads(tenant_id, lower(email))
    WHERE deleted_at IS NULL AND email IS NOT NULL;

CREATE TABLE lead_kept_duplicate_pairs (
    tenant_id bigint NOT NULL REFERENCES tenants(id),
    left_id bigint NOT NULL REFERENCES leads(id),
    right_id bigint NOT NULL REFERENCES leads(id),
    reviewed_by bigint REFERENCES users(id),
    reviewed_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, left_id, right_id),
    CHECK (left_id < right_id)
);
