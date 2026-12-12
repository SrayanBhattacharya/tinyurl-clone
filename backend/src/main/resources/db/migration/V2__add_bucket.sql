ALTER TABLE url_mappings ADD COLUMN bucket VARCHAR(1);
UPDATE url_mappings SET bucket = left(short_url, 1);
ALTER TABLE url_mappings ALTER COLUMN bucket SET NOT NULL;
ALTER TABLE url_mappings DROP CONSTRAINT url_mappings_pkey;
ALTER TABLE url_mappings ADD PRIMARY KEY (bucket, short_url);
ALTER TABLE url_mappings ADD CONSTRAINT url_mappings_bucket_chk CHECK (bucket = left(short_url, 1));
DROP INDEX idx_url_mappings_expiry;
CREATE INDEX idx_url_mappings_free ON url_mappings (bucket, expiry_time);