ALTER TABLE refunds
    ADD COLUMN return_lines jsonb,
    ADD CONSTRAINT ck_refund_return_lines_array CHECK (return_lines IS NULL OR jsonb_typeof(return_lines) = 'array');
