CREATE TABLE IF NOT EXISTS transfer_assignment_cursors (
                                                           id BIGINT NOT NULL AUTO_INCREMENT,
                                                           tenant_public_id VARCHAR(36) NOT NULL,
    department VARCHAR(150) NOT NULL,
    last_user_id BIGINT NULL,

    PRIMARY KEY (id),

    CONSTRAINT uk_transfer_cursor_tenant_department
    UNIQUE (tenant_public_id, department)
    );