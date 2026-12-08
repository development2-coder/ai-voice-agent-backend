
package com.infinitio.aivoiceplatform.flow.service.impl.node;

import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionContextKeys;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionStatus;
import com.infinitio.aivoiceplatform.flow.constant.FlowMessages;
import com.infinitio.aivoiceplatform.flow.dto.response.FlowNodeExecutionResult;
import com.infinitio.aivoiceplatform.flow.entity.FlowExecution;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;
import com.infinitio.aivoiceplatform.flow.service.FlowContextService;
import com.infinitio.aivoiceplatform.flow.constant.FlowNodeType;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Executes Flow TRANSFER nodes.
 *
 * <p>
 * This handler prepares a provider-independent transfer instruction.
 * Telephony execution remains the responsibility of the telephony layer.
 * </p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TransferNodeHandler implements FlowNodeHandler {

    private static final String DESTINATION = "destination";
    private static final String MESSAGE = "message";
    private static final String TRANSFER_MODE = "transferMode";
    private static final String FALLBACK_STRATEGY = "fallbackStrategy";
    private static final String FALLBACK_DESTINATION = "fallbackDestination";
    private static final String FALLBACK_MESSAGE = "fallbackMessage";

    private static final String DIRECT = "DIRECT";
    private static final String WARM = "WARM";
    private static final String AI = "AI";
    private static final String DEPARTMENT = "DEPARTMENT";

    private static final String ACTION = "TRANSFER";

    private static final String COMPLAINT_DEPARTMENT = "complaintDepartment";
    private static final String COMPLAINT_SUBJECT = "complaintSubject";
    private static final String COMPLAINT_DESCRIPTION = "complaintDescription";
    private static final String COMPLAINT_SUMMARY = "complaintSummary";
    private static final String COMPLAINT_PRIORITY = "complaintPriority";
    private static final String CUSTOMER_NAME = "customerName";
    private static final String CUSTOMER_MOBILE = "customerMobile";
    private static final String CUSTOMER_INPUTS_VARIABLE = "customerInputsVariable";

    private final ObjectMapper objectMapper;
    private final FlowContextService flowContextService;

    @Override
    public FlowNodeExecutionResult handle(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> context) {

        log.info(
                "Executing TRANSFER node. executionPublicId={}, nodeKey={}",
                execution.getPublicId(),
                node.getNodeKey()
        );

        Map<String, Object> configuration =
                parseConfiguration(node.getConfiguration());

        String destination = resolveString(
                configuration, DESTINATION, context);

        String message = resolveString(
                configuration, MESSAGE, context);

        String transferMode = normalizeTransferMode(
                resolveString(configuration, TRANSFER_MODE, context));

        String fallbackStrategy = WARM.equalsIgnoreCase(transferMode)
                ? "HANGUP"
                : normalizeFallbackStrategy(
                resolveString(configuration, FALLBACK_STRATEGY, context));

// DIRECT transfer requires a configured destination.
// WARM transfer will use the assigned supervisor's mobile number.
        if (DIRECT.equals(transferMode)
                && (destination == null || destination.isBlank())) {

            throw new IllegalArgumentException(
                    FlowMessages.TRANSFER_DESTINATION_REQUIRED);
        }

        if (WARM.equals(transferMode)) {


            boolean requireHumanTransferApproval =
                    Boolean.parseBoolean(
                            String.valueOf(
                                    configuration.getOrDefault(
                                            "requireHumanTransferApproval",
                                            false
                                    )
                            )
                    );

            if (requireHumanTransferApproval) {

                String intentRoute = String.valueOf(
                        context.getOrDefault("intentRoute", "")
                );

                String transferDecisionRoute = String.valueOf(
                        context.getOrDefault("transferDecisionRoute", "")
                );

                boolean directHumanRequest =
                        "HUMAN_REQUEST".equalsIgnoreCase(intentRoute);

                boolean acceptedTransferOffer =
                        "YES".equalsIgnoreCase(transferDecisionRoute);

                if (!directHumanRequest && !acceptedTransferOffer) {

                    throw new IllegalStateException(
                            "WARM transfer rejected because human transfer " +
                                    "was not requested or accepted by the customer."
                    );
                }

                log.info(
                        "Human transfer authorization validated. " +
                                "executionPublicId={}, intentRoute={}, decisionRoute={}",
                        execution.getPublicId(),
                        intentRoute,
                        transferDecisionRoute
                );
            }

            String rawDepartment = resolveString(
                    configuration,
                    COMPLAINT_DEPARTMENT,
                    context
            );

            log.info(
                    "TRANSFER DEBUG: configuredDepartment={}, resolvedDepartment={}",
                    configuration.get(COMPLAINT_DEPARTMENT),
                    rawDepartment
            );

//            String department = normalizeComplaintDepartment(rawDepartment);


            String department = normalizeComplaintDepartment(
                    resolveString(configuration, COMPLAINT_DEPARTMENT, context)
            );

            String subject = resolveString(
                    configuration, COMPLAINT_SUBJECT, context
            );

            if (department == null || department.isBlank()) {
                throw new IllegalArgumentException(
                        "complaintDepartment is required for WARM transfer."
                );
            }

            if (subject == null || subject.isBlank()) {
                throw new IllegalArgumentException(
                        "complaintSubject is required for WARM transfer."
                );
            }

            context.put(COMPLAINT_DEPARTMENT, department);
            context.put(COMPLAINT_SUBJECT, subject);

//            String subject = resolveString(
//                    configuration, COMPLAINT_SUBJECT, context);

            if (department == null || department.isBlank()) {
                throw new IllegalArgumentException(
                        "complaintDepartment is required for WARM transfer.");
            }

            if (subject == null || subject.isBlank()) {
                throw new IllegalArgumentException(
                        "complaintSubject is required for WARM transfer.");
            }

            context.put("complaintDepartment", department);
            context.put("complaintSubject", subject);

            putIfPresent(context, "complaintDescription",
                    resolveString(configuration, COMPLAINT_DESCRIPTION, context));

            putIfPresent(context, "complaintSummary",
                    resolveString(configuration, COMPLAINT_SUMMARY, context));

            putIfPresent(context, "complaintPriority",
                    resolveString(configuration, COMPLAINT_PRIORITY, context));

            putIfPresent(context, "customerName",
                    resolveString(configuration, CUSTOMER_NAME, context));

            putIfPresent(context, "customerMobile",
                    resolveString(configuration, CUSTOMER_MOBILE, context));

            putIfPresent(context, "customerInputsVariable",
                    resolveString(configuration, CUSTOMER_INPUTS_VARIABLE, context));
        }



//        String message = resolveString(
//                configuration, MESSAGE, context);
//
//        String transferMode = normalizeTransferMode(
//                resolveString(configuration, TRANSFER_MODE, context));
//
//        String fallbackStrategy = normalizeFallbackStrategy(
//                resolveString(configuration, FALLBACK_STRATEGY, context));

        String fallbackDestination = resolveString(
                configuration, FALLBACK_DESTINATION, context);

        if ("HANGUP".equals(fallbackStrategy)) {
            fallbackDestination = null;
        }

        String fallbackMessage = resolveString(
                configuration, FALLBACK_MESSAGE, context);

        if (DEPARTMENT.equals(fallbackStrategy)
                && (fallbackDestination == null
                || fallbackDestination.isBlank())) {

            throw new IllegalArgumentException(
                    "fallbackDestination is required when "
                            + "fallbackStrategy is DEPARTMENT.");
        }

        if (destination != null && !destination.isBlank()) {
            context.put(
                    FlowExecutionContextKeys.TRANSFER_DESTINATION,
                    destination
            );
        }

        if (message != null && !message.isBlank()) {
            context.put(
                    FlowExecutionContextKeys.TRANSFER_MESSAGE,
                    message
            );
        }



        /*
         * These are runtime context values. The flow execution layer
         * must pass them into TransferCallRequestDto before invoking
         * TelephonyTransferExecutionService.
         */
        context.put("transferMode", transferMode);
        context.put("fallbackStrategy", fallbackStrategy);

        if (fallbackDestination != null
                && !fallbackDestination.isBlank()) {
            context.put("fallbackDestination", fallbackDestination);
        }

        if (fallbackMessage != null && !fallbackMessage.isBlank()) {
            context.put("fallbackMessage", fallbackMessage);
        }

        log.info(
                "Transfer instruction prepared. executionPublicId={}, "
                        + "nodeKey={}, mode={}, fallbackStrategy={}",
                execution.getPublicId(),
                node.getNodeKey(),
                transferMode,
                fallbackStrategy
        );

        boolean warmTransfer = WARM.equalsIgnoreCase(transferMode);

        return FlowNodeExecutionResult.builder()
                .status(
                        warmTransfer
                                ? FlowExecutionStatus.WARM_TRANSFER_PENDING
                                : FlowExecutionStatus.TRANSFERRED
                )
                .action(ACTION)
                .outputText(message)
                .waiting(false)
                .completed(false)
                .transferred(!warmTransfer)
                .warmTransferPending(warmTransfer)
                .context(context)
                .build();
    }

    private String normalizeComplaintDepartment(String rawDepartment) {

        if (rawDepartment == null || rawDepartment.isBlank()) {
            throw new IllegalArgumentException(
                    "Complaint department is missing."
            );
        }

        String department = rawDepartment.trim();

        /*
         * Handle an AI response containing multiple fields, such as:
         *
         * 1. complaintDepartment: BILLING
         * 2. complaintSubject: Payment discrepancy
         * 3. complaintDescription: ...
         *
         * Extract only the complaintDepartment value.
         */
        if (department.contains("\n") || department.contains("\r")
                || department.toLowerCase().contains("complaintdepartment:")) {

            String extractedDepartment = null;

            for (String line : department.split("\\R")) {

                String normalizedLine = line.trim();

                if (normalizedLine.toLowerCase()
                        .contains("complaintdepartment:")) {

                    int separator =
                            normalizedLine.toLowerCase()
                                    .indexOf("complaintdepartment:");

                    extractedDepartment = normalizedLine.substring(
                            separator + "complaintdepartment:".length()
                    ).trim();

                    // Remove optional surrounding quotes.
                    extractedDepartment = extractedDepartment
                            .replaceAll("^[\"'`]+|[\"'`]+$", "")
                            .trim();

                    break;
                }
            }

            if (extractedDepartment == null
                    || extractedDepartment.isBlank()) {

                throw new IllegalArgumentException(
                        "Could not extract complaintDepartment from AI response."
                );
            }

            department = extractedDepartment;
        }

        department = department.trim();

        if (department.isBlank()
                || department.length() > 150
                || department.contains("\n")
                || department.contains("\r")) {

            throw new IllegalArgumentException(
                    "Invalid complaint department. Expected one department name."
            );
        }

        if (department.contains(":")) {
            throw new IllegalArgumentException(
                    "Invalid complaint department: " + department
            );
        }

        return department.toUpperCase(java.util.Locale.ROOT);
    }

    private Map<String, Object> parseConfiguration(
            String configuration) {

        try {
            if (configuration == null || configuration.isBlank()) {
                return Map.of();
            }

            return objectMapper.readValue(
                    configuration,
                    new TypeReference<Map<String, Object>>() {
                    }
            );

        } catch (Exception exception) {
            log.error(
                    "Unable to parse TRANSFER node configuration.",
                    exception
            );

            throw new IllegalArgumentException(
                    FlowMessages.INVALID_CONFIGURATION,
                    exception
            );
        }
    }

    private String resolveString(
            Map<String, Object> configuration,
            String key,
            Map<String, Object> context) {

        Object value = configuration.get(key);

        if (value == null) {
            return null;
        }

        return flowContextService.replaceVariables(
                value.toString(),
                context
        );
    }

    private void putIfPresent(
            Map<String, Object> context,
            String key,
            String value) {

        if (value != null && !value.isBlank()) {
            context.put(key, value);
        }
    }

    private String normalizeTransferMode(String value) {
        String mode = value == null || value.isBlank()
                ? DIRECT
                : value.trim().toUpperCase();

        if (!DIRECT.equals(mode) && !WARM.equals(mode)) {
            throw new IllegalArgumentException(
                    "Unsupported transferMode: " + mode);
        }

        return mode;
    }

    private String normalizeFallbackStrategy(String value) {
        String strategy = value == null || value.isBlank()
                ? AI
                : value.trim().toUpperCase();

        if (!AI.equals(strategy) && !DEPARTMENT.equals(strategy)
                && !"HANGUP".equals(strategy)) {
            throw new IllegalArgumentException(
                    "Unsupported fallbackStrategy: " + strategy);
        }

        return strategy;
    }

    @Override
    public FlowNodeType getNodeType() {
        return FlowNodeType.TRANSFER;
    }
}
