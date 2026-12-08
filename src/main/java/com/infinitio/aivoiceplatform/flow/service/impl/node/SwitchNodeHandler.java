package com.infinitio.aivoiceplatform.flow.service.impl.node;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionContextKeys;
import com.infinitio.aivoiceplatform.flow.constant.FlowNodeType;
import com.infinitio.aivoiceplatform.flow.dto.response.FlowNodeExecutionResult;
import com.infinitio.aivoiceplatform.flow.entity.FlowExecution;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class SwitchNodeHandler implements FlowNodeHandler {

    private static final String ACTION_SWITCH =
            "EVALUATE_SWITCH";

    private static final String DEFAULT_PORT =
            "default";

    private static final Set<String> SUPPORTED_OPERATORS = Set.of(
            "EQUALS",
            "NOT_EQUALS",
            "CONTAINS",
            "STARTS_WITH",
            "ENDS_WITH",
            "GREATER_THAN",
            "LESS_THAN",
            "GREATER_THAN_OR_EQUALS",
            "LESS_THAN_OR_EQUALS",
            "EXISTS",
            "NOT_EXISTS",
            "IS_EMPTY",
            "IS_NOT_EMPTY"
    );

    private final ObjectMapper objectMapper;

    @Override
    public FlowNodeType getNodeType() {
        return FlowNodeType.SWITCH;
    }

    @Override
    public FlowNodeExecutionResult handle(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> context) {

        if (execution == null || node == null || context == null) {
            throw new IllegalArgumentException(
                    "Execution, node and context are required for SWITCH."
            );
        }

        Map<String, Object> configuration =
                parseConfiguration(node.getConfiguration());

        String variablePath = requiredString(
                configuration,
                "valueToEvaluate"
        );

        Object actualValue = resolveContextValue(
                context,
                variablePath
        );

        if (actualValue == null) {

            log.warn(
                    "SWITCH variable resolved to null. executionPublicId={}, " +
                            "nodeKey={}, variablePath={}, availableContextKeys={}",
                    execution.getPublicId(),
                    node.getNodeKey(),
                    variablePath,
                    context.keySet()
            );
        }

        List<Map<String, Object>> cases =
                resolveCases(configuration);

        log.info(
                "SWITCH evaluation details. executionPublicId={}, nodeKey={}, " +
                        "variablePath={}, actualValue={}, caseCount={}, cases={}",
                execution.getPublicId(),
                node.getNodeKey(),
                variablePath,
                actualValue,
                cases.size(),
                cases
        );

        String selectedOutputPort = null;
        String matchedCaseLabel = null;

        log.info(
                "Executing SWITCH node. executionPublicId={}, nodeKey={}, variable={}",
                execution.getPublicId(),
                node.getNodeKey(),
                variablePath
        );

        for (Map<String, Object> switchCase : cases) {

            String caseId = requiredString(
                    switchCase,
                    "caseId"
            );

            String label = optionalString(
                    switchCase,
                    "label",
                    caseId
            );

            String operator = requiredString(
                    switchCase,
                    "operator"
            ).toUpperCase();

            String expectedValue = optionalString(
                    switchCase,
                    "value",
                    null
            );

            validateCaseId(caseId);
            validateOperator(operator);

            if (matches(
                    actualValue,
                    operator,
                    expectedValue
            )) {

                selectedOutputPort = "case_" + caseId;
                matchedCaseLabel = label;

                break;
            }
        }

        if (selectedOutputPort == null) {

            selectedOutputPort = optionalString(
                    configuration,
                    "defaultOutputPort",
                    DEFAULT_PORT
            );

            log.info(
                    "SWITCH default output selected. executionPublicId={}, " +
                            "nodeKey={}, outputPort={}",
                    execution.getPublicId(),
                    node.getNodeKey(),
                    selectedOutputPort
            );

        } else {

            log.info(
                    "SWITCH case matched. executionPublicId={}, nodeKey={}, " +
                            "caseLabel={}, outputPort={}",
                    execution.getPublicId(),
                    node.getNodeKey(),
                    matchedCaseLabel,
                    selectedOutputPort
            );
        }


        String matchedCaseVariable = optionalString(
                configuration,
                "matchedCaseVariable",
                null
        );

        if (matchedCaseVariable != null
                && !matchedCaseVariable.isBlank()) {

            context.put(
                    matchedCaseVariable,
                    matchedCaseLabel == null
                            ? "DEFAULT"
                            : matchedCaseLabel
            );
        }

        context.put(
                FlowExecutionContextKeys.SELECTED_OUTPUT_PORT,
                selectedOutputPort
        );

        return FlowNodeExecutionResult.builder()
                .action(ACTION_SWITCH)
                .waiting(false)
                .completed(false)
                .transferred(false)
                .context(context)
                .build();
    }

    private Map<String, Object> parseConfiguration(
            String configurationJson) {

        if (configurationJson == null ||
                configurationJson.isBlank()) {

            throw new IllegalArgumentException(
                    "SWITCH node configuration cannot be empty."
            );
        }

        try {
            return objectMapper.readValue(
                    configurationJson,
                    new TypeReference<Map<String, Object>>() {}
            );

        } catch (Exception exception) {

            log.error(
                    "Unable to parse SWITCH configuration.",
                    exception
            );

            throw new IllegalArgumentException(
                    "Invalid SWITCH node configuration.",
                    exception
            );
        }
    }

    private List<Map<String, Object>> resolveCases(
            Map<String, Object> configuration) {

        Object rawCases = configuration.get("cases");

        if (!(rawCases instanceof List<?> caseList)) {
            throw new IllegalArgumentException(
                    "SWITCH configuration requires a cases array."
            );
        }

        return caseList.stream()
                .map(item -> {

                    if (!(item instanceof Map<?, ?> rawMap)) {
                        throw new IllegalArgumentException(
                                "Each SWITCH case must be an object."
                        );
                    }

                    Map<String, Object> result =
                            new java.util.LinkedHashMap<>();

                    rawMap.forEach((key, value) ->
                            result.put(String.valueOf(key), value)
                    );

                    return result;
                })
                .toList();
    }

    private Object resolveContextValue(
            Map<String, Object> context,
            String variablePath) {

        String path = variablePath.trim();

        if (path.startsWith("{{") && path.endsWith("}}")) {
            path = path.substring(2, path.length() - 2).trim();
        }

        if (path.isBlank()) {
            throw new IllegalArgumentException(
                    "SWITCH valueToEvaluate cannot be blank."
            );
        }

        Object value = context;

        for (String part : path.split("\\.")) {

            if (!(value instanceof Map<?, ?> map)) {
                return null;
            }

            value = map.get(part);
        }

        return value;
    }

    private boolean matches(
            Object actualValue,
            String operator,
            String expectedValue) {

        String actual = actualValue == null
                ? null
                : String.valueOf(actualValue);

        String expected = expectedValue == null
                ? null
                : expectedValue.trim();

        return switch (operator) {

            case "EQUALS" ->
                    actual != null &&
                            expected != null &&
                            actual.equalsIgnoreCase(expected);

            case "NOT_EQUALS" ->
                    actual != null &&
                            expected != null &&
                            !actual.equalsIgnoreCase(expected);

            case "CONTAINS" ->
                    actual != null &&
                            expected != null &&
                            actual.toLowerCase().contains(
                                    expected.toLowerCase()
                            );

            case "STARTS_WITH" ->
                    actual != null &&
                            expected != null &&
                            actual.toLowerCase().startsWith(
                                    expected.toLowerCase()
                            );

            case "ENDS_WITH" ->
                    actual != null &&
                            expected != null &&
                            actual.toLowerCase().endsWith(
                                    expected.toLowerCase()
                            );

            case "GREATER_THAN" ->
                    compareNumbers(actual, expected) > 0;

            case "LESS_THAN" ->
                    compareNumbers(actual, expected) < 0;

            case "GREATER_THAN_OR_EQUALS" ->
                    compareNumbers(actual, expected) >= 0;

            case "LESS_THAN_OR_EQUALS" ->
                    compareNumbers(actual, expected) <= 0;

            case "EXISTS" ->
                    actualValue != null;

            case "NOT_EXISTS" ->
                    actualValue == null;

            case "IS_EMPTY" ->
                    actual == null || actual.isBlank();

            case "IS_NOT_EMPTY" ->
                    actual != null && !actual.isBlank();

            default -> false;
        };
    }

    private int compareNumbers(
            String actual,
            String expected) {

        if (actual == null || expected == null) {
            throw new IllegalArgumentException(
                    "Numeric comparison requires both actual and expected values."
            );
        }

        try {
            double actualNumber = Double.parseDouble(actual.trim());
            double expectedNumber = Double.parseDouble(expected.trim());

            return Double.compare(actualNumber, expectedNumber);

        } catch (NumberFormatException exception) {

            log.warn(
                    "Invalid numeric values in SWITCH comparison."
            );

            throw new IllegalArgumentException(
                    "SWITCH numeric comparison requires numeric values.",
                    exception
            );
        }
    }

    private void validateOperator(String operator) {

        if (!SUPPORTED_OPERATORS.contains(operator)) {
            throw new IllegalArgumentException(
                    "Unsupported SWITCH operator: " + operator
            );
        }
    }

    private void validateCaseId(String caseId) {

        if (!caseId.matches("[A-Za-z0-9_-]{1,60}")) {
            throw new IllegalArgumentException(
                    "Invalid SWITCH caseId: " + caseId
            );
        }
    }

    private String requiredString(
            Map<String, Object> configuration,
            String key) {

        Object value = configuration.get(key);

        if (value == null || String.valueOf(value).isBlank()) {
            throw new IllegalArgumentException(
                    "SWITCH configuration requires: " + key
            );
        }

        return String.valueOf(value).trim();
    }

    private String optionalString(
            Map<String, Object> configuration,
            String key,
            String defaultValue) {

        Object value = configuration.get(key);

        if (value == null) {
            return defaultValue;
        }

        String result = String.valueOf(value).trim();

        return result.isBlank() ? defaultValue : result;
    }
}