package com.infinitio.aivoiceplatform.flow.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.flow.dto.response.FlowNodeExecutionLogResponse;
import com.infinitio.aivoiceplatform.flow.entity.FlowExecution;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;
import com.infinitio.aivoiceplatform.flow.entity.FlowNodeExecutionLog;
import com.infinitio.aivoiceplatform.flow.repository.FlowNodeExecutionLogRepository;
import com.infinitio.aivoiceplatform.flow.service.FlowNodeExecutionLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional
public class FlowNodeExecutionLogServiceImpl
        implements FlowNodeExecutionLogService {

    private static final Integer NOT_DELETED = 0;

    private final FlowNodeExecutionLogRepository repository;

    private final ObjectMapper objectMapper;

    @Override
    public void recordStarted(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> inputData) {

        long count = repository.countByFlowExecutionId(
                execution.getId()
        );

        FlowNodeExecutionLog log =
                FlowNodeExecutionLog.builder()
                        .flowExecution(execution)
                        .flowNode(node)
                        .nodeKey(node.getNodeKey())
                        .nodeType(node.getNodeType().name())
                        .executionOrder((int) count + 1)
                        .status("RUNNING")
                        .inputData(writeJson(inputData))
                        .outputData(null)
                        .startedAt(LocalDateTime.now())
                        .createdBy(execution.getCreatedBy())
                        .build();

        repository.save(log);
    }

    @Override
    public void recordCompleted(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> inputData,
            Map<String, Object> outputData,
            String outputText,
            String status) {

        List<FlowNodeExecutionLog> logs =
                repository
                        .findByFlowExecutionPublicIdAndNodeKeyAndIsDeletedOrderByExecutionOrderDesc(
                                execution.getPublicId(),
                                node.getNodeKey(),
                                NOT_DELETED
                        );

        FlowNodeExecutionLog log = logs.stream()
                .filter(item -> "RUNNING".equals(item.getStatus()))
                .findFirst()
                .orElse(null);

        if (log == null) {
            return;
        }

        log.setInputData(writeJson(inputData));
        log.setOutputData(writeJson(outputData));
        log.setOutputText(outputText);
        log.setStatus(status);
        log.setCompletedAt(LocalDateTime.now());

        repository.save(log);
    }

    @Override
    @Transactional(readOnly = true)
    public List<FlowNodeExecutionLogResponse> getExecutionHistory(
            String executionPublicId) {

        return repository
                .findByFlowExecutionPublicIdAndIsDeletedOrderByExecutionOrderAsc(
                        executionPublicId,
                        NOT_DELETED
                )
                .stream()
                .map(log -> FlowNodeExecutionLogResponse.builder()
                        .publicId(log.getPublicId())
                        .nodeKey(log.getNodeKey())
                        .nodeType(log.getNodeType())
                        .nodeName(log.getFlowNode().getName())
                        .executionOrder(log.getExecutionOrder())
                        .status(log.getStatus())
                        .inputData(readJson(log.getInputData()))
                        .outputData(readJson(log.getOutputData()))
                        .outputText(log.getOutputText())
                        .errorMessage(log.getErrorMessage())
                        .startedAt(log.getStartedAt())
                        .completedAt(log.getCompletedAt())
                        .build())
                .toList();
    }

    private String writeJson(Map<String, Object> data) {
        try {
            return objectMapper.writeValueAsString(
                    data == null ? Collections.emptyMap() : data
            );
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Unable to serialize node execution data.",
                    exception
            );
        }
    }

    private Map<String, Object> readJson(String json) {
        try {
            if (json == null || json.isBlank()) {
                return Collections.emptyMap();
            }

            return objectMapper.readValue(
                    json,
                    new TypeReference<Map<String, Object>>() {}
            );
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Unable to deserialize node execution data.",
                    exception
            );
        }
    }
}