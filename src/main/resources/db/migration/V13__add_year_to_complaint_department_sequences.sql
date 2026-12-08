
-- Add a year component to the tenant + department sequence key.
-- Preserve existing sequence counters by assigning the current year.

ALTER TABLE complaint_department_sequences
    ADD COLUMN sequence_year INT NULL AFTER department_key;

UPDATE complaint_department_sequences
SET sequence_year = YEAR(CURRENT_DATE())
WHERE sequence_year IS NULL;

ALTER TABLE complaint_department_sequences
    MODIFY COLUMN sequence_year INT NOT NULL;

-- IMPORTANT:
-- Create the replacement index BEFORE dropping the old index.
-- This ensures that the tenant foreign key continues to have
-- a supporting index throughout the migration.

ALTER TABLE complaint_department_sequences
    ADD UNIQUE KEY uk_complaint_department_sequence_year
    (tenant_id, department_key, sequence_year);

ALTER TABLE complaint_department_sequences
DROP INDEX uk_complaint_department_sequence;

-- Allow longer tenant-readable complaint numbers.
ALTER TABLE complaints
    MODIFY COLUMN complaint_number VARCHAR(255) NOT NULL;
