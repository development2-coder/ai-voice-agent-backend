CREATE TABLE flow_node_execution_logs
(
    id BIGINT NOT NULL AUTO_INCREMENT,

    public_id VARCHAR(36) NOT NULL,

    flow_execution_id BIGINT NOT NULL,

    flow_node_id BIGINT NOT NULL,

    node_key VARCHAR(100) NOT NULL,

    node_type VARCHAR(40) NOT NULL,

    execution_order INT NOT NULL,

    status VARCHAR(30) NOT NULL,

    input_data LONGTEXT NULL,

    output_data LONGTEXT NULL,

    output_text LONGTEXT NULL,

    error_message TEXT NULL,

    started_at DATETIME NOT NULL,

    completed_at DATETIME NULL,

    is_active INT NOT NULL DEFAULT 1,

    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,

    created_by BIGINT NOT NULL,

    updated_at DATETIME NULL,

    updated_by BIGINT NULL,

    is_deleted INT NOT NULL DEFAULT 0,

    deleted_at DATETIME NULL,

    PRIMARY KEY (id),

    UNIQUE KEY uk_flow_node_execution_log_public_id (public_id),

    KEY idx_node_log_execution_order
        (flow_execution_id, execution_order),

    KEY idx_node_log_execution_node
        (flow_execution_id, node_key),

    CONSTRAINT fk_node_log_execution
        FOREIGN KEY (flow_execution_id)
            REFERENCES flow_executions (id),

    CONSTRAINT fk_node_log_node
        FOREIGN KEY (flow_node_id)
            REFERENCES flow_nodes (id)
);