ALTER TABLE phone_numbers
    ADD COLUMN tenant_id BIGINT NULL;

ALTER TABLE phone_numbers
    MODIFY COLUMN agent_id BIGINT NULL;

ALTER TABLE phone_numbers
    ADD CONSTRAINT fk_phone_numbers_tenant
        FOREIGN KEY (tenant_id) REFERENCES tenants(id);

UPDATE phone_numbers pn
    JOIN agents a ON a.id = pn.agent_id
    SET pn.tenant_id = a.tenant_id
WHERE pn.tenant_id IS NULL;