package com.infinitio.aivoiceplatform.flow.service.impl.node;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionContextKeys;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionStatus;
import com.infinitio.aivoiceplatform.flow.constant.FlowMessages;
import com.infinitio.aivoiceplatform.flow.constant.FlowNodeType;
import com.infinitio.aivoiceplatform.flow.dto.response.FlowNodeExecutionResult;
import com.infinitio.aivoiceplatform.flow.entity.FlowExecution;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class InputNodeHandler implements FlowNodeHandler {

    private final ObjectMapper objectMapper;

    @Override
    public FlowNodeType getNodeType() {
        return FlowNodeType.USER_INPUT;
    }

    @Override
    public FlowNodeExecutionResult handle(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> context) {

        if (execution == null || node == null || context == null) {
            throw new IllegalArgumentException(
                    "Execution, node and context are required."
            );
        }

        Map<String, Object> configuration =
                readConfiguration(node.getConfiguration());

        String message = getString(configuration, "message");

        Object configuredFields = configuration.get("fields");

        // New multi-field configuration.
        if (configuredFields instanceof List<?> fields
                && !fields.isEmpty()) {

            return handleMultiFieldInput(
                    execution,
                    node,
                    context,
                    configuration,
                    fields,
                    message
            );
        }


        // Backward compatibility for existing single-variable nodes.
        String variable = getString(configuration, "variable");

        if (variable == null || variable.isBlank()) {
            variable = getString(configuration, "variableName");
        }

        if (variable == null || variable.isBlank()) {
            throw new IllegalArgumentException(
                    FlowMessages.INVALID_CONFIGURATION
            );
        }

        // Support both message and prompt configurations.
        String prompt = getString(configuration, "prompt");

        String output = combineMessage(message, prompt);

        context.put(
                FlowExecutionContextKeys.WAITING_VARIABLE,
                variable
        );

        context.put(
                FlowExecutionContextKeys.WAITING_INPUT_PROMPT,
                output
        );

        log.info(
                "Single-field USER_INPUT started. " +
                        "executionPublicId={}, nodeKey={}, variable={}, promptPresent={}",
                execution.getPublicId(),
                node.getNodeKey(),
                variable,
                output != null && !output.isBlank()
        );

        return waitingResult(output, context);

    }

    private FlowNodeExecutionResult handleMultiFieldInput(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> context,
            Map<String, Object> configuration,
            List<?> configuredFields,
            String message) {

        String inputVariable =
                getString(configuration, "inputVariable");

        if (inputVariable == null || inputVariable.isBlank()) {
            throw new IllegalArgumentException(
                    "inputVariable is required for multi-field USER_INPUT."
            );
        }

        List<Map<String, Object>> fields =
                objectMapper.convertValue(
                        configuredFields,
                        new TypeReference<List<Map<String, Object>>>() {
                        }
                );

        validateFields(fields);

        context.put(
                FlowExecutionContextKeys.WAITING_INPUT_FIELDS,
                fields
        );

        context.put(
                FlowExecutionContextKeys.WAITING_INPUT_INDEX,
                0
        );

        context.put(
                FlowExecutionContextKeys.WAITING_INPUT_OBJECT,
                inputVariable
        );

        context.put(
                FlowExecutionContextKeys.WAITING_INPUT_VALUES,
                new HashMap<String, Object>()
        );

        String firstQuestion =
                getString(fields.get(0), "question");

        String output = combineMessage(message, firstQuestion);

        log.info(
                "Multi-field USER_INPUT started. executionPublicId={}, "
                        + "nodeKey={}, fieldCount={}",
                execution.getPublicId(),
                node.getNodeKey(),
                fields.size()
        );


        log.info(
                "USER_INPUT node waiting for caller response. " +
                        "callId={}, executionPublicId={}, nodeKey={}, " +
                        "inputVariable={}, fieldIndex={}, fieldName={}, fieldCount={}",
                context.get(FlowExecutionContextKeys.CALL_ID),
                execution.getPublicId(),
                node.getNodeKey(),
                inputVariable,
                0,
                getString(fields.get(0), "name"),
                fields.size()
        );


        return waitingResult(output, context);
    }


    private void validateFields(List<Map<String, Object>> fields) {

        if (fields == null || fields.isEmpty()) {
            throw new IllegalArgumentException(
                    "At least one USER_INPUT field is required."
            );
        }

        java.util.Set<String> fieldNames = new java.util.HashSet<>();

        for (Map<String, Object> field : fields) {

            String name = getString(field, "name");
            String question = getString(field, "question");

            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException(
                        "Every USER_INPUT field must have a name."
                );
            }

            if (question == null || question.isBlank()) {
                throw new IllegalArgumentException(
                        "Question is required for USER_INPUT field: " + name
                );
            }

            if (!fieldNames.add(name)) {
                throw new IllegalArgumentException(
                        "Duplicate USER_INPUT field name: " + name
                );
            }

            Object required = field.get("required");
            if (required != null
                    && !(required instanceof Boolean)
                    && !String.valueOf(required).equalsIgnoreCase("true")
                    && !String.valueOf(required).equalsIgnoreCase("false")) {

                throw new IllegalArgumentException(
                        "Invalid required value for USER_INPUT field: " + name
                );
            }
        }
    }


    private Map<String, Object> readConfiguration(
            String configurationJson) {

        if (configurationJson == null || configurationJson.isBlank()) {
            return new HashMap<>();
        }

        try {
            return objectMapper.readValue(
                    configurationJson,
                    new TypeReference<Map<String, Object>>() {
                    }
            );
        } catch (Exception exception) {
            throw new IllegalArgumentException(
                    FlowMessages.INVALID_CONFIGURATION,
                    exception
            );
        }
    }

    private String getString(
            Map<String, Object> map,
            String key) {

        Object value = map.get(key);

        return value == null
                ? null
                : String.valueOf(value).trim();
    }

    private String combineMessage(
            String message,
            String question) {

        if (message == null || message.isBlank()) {
            return question;
        }

        return message + " " + question;
    }

    private FlowNodeExecutionResult waitingResult(
            String output,
            Map<String, Object> context) {

        return FlowNodeExecutionResult.builder()
                .status(FlowExecutionStatus.WAITING_FOR_INPUT)
                .action("WAIT_FOR_INPUT")
                .outputText(output)
                .waiting(true)
                .completed(false)
                .transferred(false)
                .context(context)
                .build();
    }
}