ALTER TABLE complaints
    ADD CONSTRAINT uk_complaint_call_id
        UNIQUE (call_id);