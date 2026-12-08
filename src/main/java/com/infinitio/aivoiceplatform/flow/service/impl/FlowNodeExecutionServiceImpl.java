package com.infinitio.aivoiceplatform.flow.service.impl;

import com.infinitio.aivoiceplatform.flow.dto.response.FlowNodeExecutionResult;
import com.infinitio.aivoiceplatform.flow.entity.FlowExecution;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;
import com.infinitio.aivoiceplatform.flow.service.FlowNodeExecutionLogService;
import com.infinitio.aivoiceplatform.flow.service.FlowNodeExecutionService;
import com.infinitio.aivoiceplatform.flow.service.FlowContextService;
import com.infinitio.aivoiceplatform.flow.service.impl.node.FlowNodeHandler;
import com.infinitio.aivoiceplatform.flow.service.impl.node.FlowNodeHandlerFactory;
import com.infinitio.aivoiceplatform.flow.repository.FlowExecutionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class FlowNodeExecutionServiceImpl
        implements FlowNodeExecutionService {

    private final FlowNodeHandlerFactory handlerFactory;

    private final FlowExecutionRepository executionRepository;

    private final FlowContextService flowContextService;

    private final FlowNodeExecutionLogService nodeExecutionLogService;

    @Override
    public FlowNodeExecutionResult execute(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> context) {

        log.info(
                "Executing flow node. execution={}, node={}, type={}",
                execution.getPublicId(),
                node.getNodeKey(),
                node.getNodeType()
        );

        execution.setCurrentNodeId(node.getId());

        execution.setContextData(
                flowContextService.writeContext(context)
        );

        executionRepository.save(execution);

        // Snapshot the context before this node executes.
        Map<String, Object> inputSnapshot =
                new java.util.HashMap<>(context);

        nodeExecutionLogService.recordStarted(
                execution,
                node,
                inputSnapshot
        );

        FlowNodeHandler handler =
                handlerFactory.getHandler(node.getNodeType());

        FlowNodeExecutionResult result =
                handler.handle(
                        execution,
                        node,
                        context
                );

        execution.setContextData(
                flowContextService.writeContext(context)
        );

        if (result.getStatus() != null) {
            execution.setStatus(result.getStatus());
        }

        executionRepository.save(execution);

        // Snapshot the context after this node executes.
        Map<String, Object> outputSnapshot =
                new java.util.HashMap<>(context);

        String nodeStatus =
                result.isWaiting()
                        ? "WAITING"
                        : result.isCompleted()
                        ? "SUCCESS"
                        : result.getStatus() != null
                        && result.getStatus().name().equals("FAILED")
                        ? "FAILED"
                        : "SUCCESS";

        nodeExecutionLogService.recordCompleted(
                execution,
                node,
                inputSnapshot,
                outputSnapshot,
                result.getOutputText(),
                nodeStatus
        );

        log.info(
                "Flow node execution completed. execution={}, node={}, action={}, status={}",
                execution.getPublicId(),
                node.getNodeKey(),
                result.getAction(),
                result.getStatus()
        );

        return result;
    }
}