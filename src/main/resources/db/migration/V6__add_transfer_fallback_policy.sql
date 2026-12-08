
-- Adds transfer policy fields without changing existing call records.
-- Existing calls continue to use DIRECT transfer behavior.

ALTER TABLE calls
    ADD COLUMN transfer_mode VARCHAR(20) DEFAULT 'DIRECT';

ALTER TABLE calls
    ADD COLUMN transfer_fallback_strategy VARCHAR(20) DEFAULT 'AI';

ALTER TABLE calls
    ADD COLUMN transfer_fallback_destination VARCHAR(50);

ALTER TABLE calls
    ADD COLUMN transfer_fallback_message VARCHAR(500);
