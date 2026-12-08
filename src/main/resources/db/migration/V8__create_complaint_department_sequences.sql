CREATE TABLE complaint_department_sequences
(
    id BIGINT NOT NULL AUTO_INCREMENT,

    tenant_id BIGINT NOT NULL,

    department_key VARCHAR(150) NOT NULL,

    last_number BIGINT NOT NULL DEFAULT 0,

    last_assigned_user_id BIGINT NULL,

    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,

    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP,

    PRIMARY KEY (id),

    CONSTRAINT uk_complaint_department_sequence
        UNIQUE (tenant_id, department_key),

    CONSTRAINT fk_complaint_sequence_tenant
        FOREIGN KEY (tenant_id)
            REFERENCES tenants (id),

    CONSTRAINT fk_complaint_sequence_supervisor
        FOREIGN KEY (last_assigned_user_id)
            REFERENCES users (id)
);