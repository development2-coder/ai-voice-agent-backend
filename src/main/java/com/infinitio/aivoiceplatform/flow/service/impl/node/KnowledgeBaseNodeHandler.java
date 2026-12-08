package com.infinitio.aivoiceplatform.flow.service.impl.node;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionContextKeys;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionStatus;
import com.infinitio.aivoiceplatform.flow.constant.FlowNodeType;
import com.infinitio.aivoiceplatform.flow.dto.response.FlowNodeExecutionResult;
import com.infinitio.aivoiceplatform.flow.entity.FlowExecution;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;
import com.infinitio.aivoiceplatform.flow.service.FlowContextService;
import com.infinitio.aivoiceplatform.knowledgebase.service.KnowledgeRetrievalService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class KnowledgeBaseNodeHandler
        implements FlowNodeHandler {

    private final ObjectMapper objectMapper;
    private final FlowContextService flowContextService;
    private final KnowledgeRetrievalService retrievalService;

    @Override
    public FlowNodeType getNodeType() {
        return FlowNodeType.KNOWLEDGE_BASE;
    }

    @Override
    public FlowNodeExecutionResult handle(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> context) {

        log.info(
                "Executing Knowledge Base node. execution={}, node={}",
                execution.getPublicId(),
                node.getNodeKey()
        );

        Map<String, Object> configuration =
                readConfiguration(node.getConfiguration());

        log.info(
                "Knowledge Base configuration received. execution={}, node={}, configKeys={}",
                execution.getPublicId(),
                node.getNodeKey(),
                configuration.keySet()
        );

        String knowledgeBasePublicId =
                required(configuration, "knowledgeBasePublicId");

        String queryTemplate =
                required(configuration, "query");

        Object outputVariableValue =
                configuration.get("outputVariable");

        String outputVariable =
                outputVariableValue == null
                        ? "knowledgeContext"
                        : String.valueOf(outputVariableValue).trim();

        if (outputVariable.isBlank()) {
            outputVariable = "knowledgeContext";
        }

        String query = flowContextService.replaceVariables(
                queryTemplate,
                context
        );

        Object tenantValue = context.get(
                FlowExecutionContextKeys.TENANT_ID
        );

        if (tenantValue == null
                || String.valueOf(tenantValue).isBlank()) {

            throw new IllegalStateException(
                    "Tenant public ID is missing from Flow context."
            );
        }

        String tenantPublicId = String.valueOf(tenantValue);

        int topK = 5;

        Object topKValue = configuration.get("topK");

        if (topKValue != null) {
            try {
                topK = Integer.parseInt(
                        String.valueOf(topKValue)
                );
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException(
                        "Knowledge Base topK must be a valid integer.",
                        exception
                );
            }
        }

        List<String> chunks = retrievalService.search(
                knowledgeBasePublicId,
                tenantPublicId,
                query,
                topK
        );

        String knowledgeContext = String.join(
                "\n\n",
                chunks
        );

        context.put(outputVariable, knowledgeContext);

        // Standard variable for use by AI Response prompts.
        context.put("knowledgeContext", knowledgeContext);

        context.put(
                "knowledgeBaseFound",
                !chunks.isEmpty()
        );

        log.info(
                "Knowledge Base retrieval completed. execution={}, kb={}, chunks={}",
                execution.getPublicId(),
                knowledgeBasePublicId,
                chunks.size()
        );

        return FlowNodeExecutionResult.builder()
                .status(FlowExecutionStatus.RUNNING)
                .action("KNOWLEDGE_BASE_RETRIEVED")
                .outputText(knowledgeContext)
                .waiting(false)
                .completed(false)
                .transferred(false)
                .context(context)
                .build();
    }

    private Map<String, Object> readConfiguration(
            String configuration) {

        if (configuration == null || configuration.isBlank()) {
            throw new IllegalArgumentException(
                    "Knowledge Base node configuration is required."
            );
        }

        try {
            return objectMapper.readValue(
                    configuration,
                    objectMapper.getTypeFactory()
                            .constructMapType(
                                    HashMap.class,
                                    String.class,
                                    Object.class
                            )
            );
        } catch (Exception exception) {
            throw new IllegalArgumentException(
                    "Invalid Knowledge Base node configuration.",
                    exception
            );
        }
    }

    private String required(
            Map<String, Object> configuration,
            String key) {

        Object value = configuration.get(key);

        if (value == null || String.valueOf(value).isBlank()) {

            log.error(
                    "Missing required Knowledge Base configuration. key={}, availableKeys={}",
                    key,
                    configuration.keySet()
            );

            throw new IllegalArgumentException(
                    "Knowledge Base node requires: " + key
            );
        }

        return String.valueOf(value).trim();
    }
}