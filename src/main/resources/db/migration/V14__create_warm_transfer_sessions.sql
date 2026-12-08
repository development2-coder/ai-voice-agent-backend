
CREATE TABLE IF NOT EXISTS telephony_warm_transfer_sessions (

                                                                id BIGINT NOT NULL AUTO_INCREMENT,

                                                                public_id VARCHAR(36) NOT NULL,
    is_active INT NOT NULL DEFAULT 1,

    created_at DATETIME NOT NULL,
    created_by BIGINT NOT NULL,

    updated_at DATETIME NULL,
    updated_by BIGINT NULL,

    is_deleted INT NOT NULL DEFAULT 0,
    deleted_at DATETIME NULL,

    provider_call_id VARCHAR(150) NOT NULL,

    bridge_sid VARCHAR(150) NULL,
    customer_leg_sid VARCHAR(150) NULL,
    supervisor_leg_sid VARCHAR(150) NULL,
    ai_leg_sid VARCHAR(150) NULL,

    transfer_status VARCHAR(40) NOT NULL,
    announcement_status VARCHAR(40) NULL,

    failure_reason VARCHAR(500) NULL,

    PRIMARY KEY (id),

    UNIQUE KEY uk_warm_transfer_public_id (public_id),
    UNIQUE KEY uk_warm_transfer_provider_call (provider_call_id),

    INDEX idx_warm_transfer_status (transfer_status)

    );
