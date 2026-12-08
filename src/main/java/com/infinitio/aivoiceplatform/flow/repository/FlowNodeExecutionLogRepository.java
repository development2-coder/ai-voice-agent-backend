package com.infinitio.aivoiceplatform.flow.repository;

import com.infinitio.aivoiceplatform.flow.entity.FlowNodeExecutionLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FlowNodeExecutionLogRepository
        extends JpaRepository<FlowNodeExecutionLog, Long> {

    List<FlowNodeExecutionLog>
    findByFlowExecutionPublicIdAndIsDeletedOrderByExecutionOrderAsc(
            String executionPublicId,
            Integer isDeleted
    );

    List<FlowNodeExecutionLog>
    findByFlowExecutionPublicIdAndNodeKeyAndIsDeletedOrderByExecutionOrderDesc(
            String executionPublicId,
            String nodeKey,
            Integer isDeleted
    );

    long countByFlowExecutionId(Long executionId);
}