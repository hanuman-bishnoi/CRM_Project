CREATE TABLE patient_prescription_upload_links (
    token_hash char(64) PRIMARY KEY,
    tenant_id bigint NOT NULL REFERENCES tenants(id),
    patient_id bigint NOT NULL REFERENCES patients(id),
    issued_by bigint NOT NULL REFERENCES users(id),
    expires_at timestamptz NOT NULL,
    redeemed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_prescription_upload_links_expiry ON patient_prescription_upload_links (tenant_id, expires_at);
