package com.infinitio.aivoiceplatform.flow.entity;

import com.infinitio.aivoiceplatform.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "flow_node_execution_logs",
        indexes = {
                @Index(
                        name = "idx_node_log_execution_order",
                        columnList = "flow_execution_id, execution_order"
                ),
                @Index(
                        name = "idx_node_log_execution_node",
                        columnList = "flow_execution_id, node_key"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class FlowNodeExecutionLog extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "flow_execution_id",
            nullable = false
    )
    private FlowExecution flowExecution;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "flow_node_id",
            nullable = false
    )
    private FlowNode flowNode;

    @Column(name = "node_key", nullable = false, length = 100)
    private String nodeKey;

    @Column(name = "node_type", nullable = false, length = 40)
    private String nodeType;

    @Column(name = "execution_order", nullable = false)
    private Integer executionOrder;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "input_data", columnDefinition = "LONGTEXT")
    private String inputData;

    @Column(name = "output_data", columnDefinition = "LONGTEXT")
    private String outputData;

    @Column(name = "output_text", columnDefinition = "LONGTEXT")
    private String outputText;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;
}