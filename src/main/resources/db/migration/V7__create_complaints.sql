
CREATE TABLE complaints
(
    id BIGINT NOT NULL AUTO_INCREMENT,

    public_id VARCHAR(36) NOT NULL,
    complaint_number VARCHAR(255) NOT NULL,

    tenant_id BIGINT NOT NULL,
    department VARCHAR(150) NOT NULL,

    customer_name VARCHAR(200),
    customer_mobile VARCHAR(20),

    subject VARCHAR(300) NOT NULL,
    description TEXT,
    conversation_summary TEXT,

    customer_inputs JSON,
    transcript JSON,

    call_id BIGINT,
    call_session_public_id VARCHAR(100),

    assigned_user_id BIGINT,

    status VARCHAR(30) NOT NULL,
    priority VARCHAR(20) NOT NULL,

    assigned_at DATETIME,
    accepted_at DATETIME,
    resolved_at DATETIME,

    is_active INT NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT NOT NULL,

    updated_at DATETIME,
    updated_by BIGINT,

    is_deleted INT NOT NULL DEFAULT 0,
    deleted_at DATETIME,

    PRIMARY KEY (id),

    CONSTRAINT uk_complaint_public_id
        UNIQUE (public_id),

    CONSTRAINT uk_complaint_number
        UNIQUE (complaint_number),

    CONSTRAINT uk_complaint_call_id
        UNIQUE (call_id),

    CONSTRAINT fk_complaint_tenant
        FOREIGN KEY (tenant_id)
            REFERENCES tenants (id),

    CONSTRAINT fk_complaint_call
        FOREIGN KEY (call_id)
            REFERENCES calls (id),

    CONSTRAINT fk_complaint_supervisor
        FOREIGN KEY (assigned_user_id)
            REFERENCES users (id),

    INDEX idx_complaint_tenant_department
        (tenant_id, department),

    INDEX idx_complaint_assigned_user
        (assigned_user_id),

    INDEX idx_complaint_status
        (status),

    INDEX idx_complaint_call
        (call_id),

    INDEX idx_complaint_created_at
        (created_at)
)
    ENGINE=InnoDB
DEFAULT CHARSET=utf8mb4
COLLATE=utf8mb4_0900_ai_ci;
