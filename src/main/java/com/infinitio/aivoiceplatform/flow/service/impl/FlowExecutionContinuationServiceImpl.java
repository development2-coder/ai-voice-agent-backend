package com.infinitio.aivoiceplatform.flow.service.impl;

import com.infinitio.aivoiceplatform.exception.ResourceNotFoundException;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionContextKeys;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionStatus;
import com.infinitio.aivoiceplatform.flow.constant.FlowMessages;
import com.infinitio.aivoiceplatform.flow.dto.request.ContinueAiResponseRequest;
import com.infinitio.aivoiceplatform.flow.dto.request.ContinueApiResponseRequest;
import com.infinitio.aivoiceplatform.flow.dto.request.ContinueFlowExecutionRequest;
import com.infinitio.aivoiceplatform.flow.dto.response.FlowExecutionResult;
import com.infinitio.aivoiceplatform.flow.entity.FlowExecution;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;
import com.infinitio.aivoiceplatform.flow.repository.FlowExecutionRepository;
import com.infinitio.aivoiceplatform.flow.repository.FlowNodeRepository;
import com.infinitio.aivoiceplatform.flow.service.FlowContextService;
import com.infinitio.aivoiceplatform.flow.service.FlowExecutionContinuationService;
import com.infinitio.aivoiceplatform.flow.service.FlowExecutionRuntimeService;
import com.infinitio.aivoiceplatform.flow.service.FlowTransitionService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Default implementation for Flow execution continuation.
 *
 * <p>
 * This service handles continuation requests and waiting-state
 * processing. Actual node execution is delegated to
 * {@link FlowExecutionRuntimeService}.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class FlowExecutionContinuationServiceImpl
        implements FlowExecutionContinuationService {

    private final FlowExecutionRepository executionRepository;

    private final FlowNodeRepository nodeRepository;

    private final FlowContextService flowContextService;

    private final FlowTransitionService transitionService;

    private final FlowExecutionRuntimeService runtimeService;

    private final ObjectMapper objectMapper;

    // =========================================================
    // NORMAL CONTINUATION
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    public FlowExecutionResult continueExecution(
            ContinueFlowExecutionRequest request) {

        log.info(
                "Continuing Flow execution. executionPublicId={}",
                request.getExecutionPublicId()
        );

        FlowExecution execution =
                findExecution(
                        request.getExecutionPublicId()
                );

        FlowExecutionStatus currentStatus = execution.getStatus();

// A late transcript must not restart an already transferred Flow.
        if (currentStatus == FlowExecutionStatus.TRANSFERRED) {

            log.info(
                    "Ignoring late STT for transferred Flow execution. executionPublicId={}",
                    execution.getPublicId()
            );

            FlowNode currentNode = findCurrentNode(execution);

            return FlowExecutionResult.builder()
                    .executionPublicId(execution.getPublicId())
                    .status(currentStatus)
                    .currentNodeKey(currentNode.getNodeKey())
                    .currentNodeType(currentNode.getNodeType().name())
                    .action("TRANSFER")
                    .waitingForInput(false)
                    .transferred(true)
                    .completed(false)
                    .context(
                            flowContextService.readContext(
                                    execution.getContextData()
                            )
                    )
                    .build();
        }

        validateExecutionState(execution);

        /*
         * Do not advance the Flow when an external operation
         * is still waiting for its response.
         *
         * AI processing is handled by ConversationAiService.
         * API processing is handled by continueWithApiResponse().
         * Timer processing is handled by continueAfterWait().
         */
//        FlowExecutionStatus currentStatus =
//                execution.getStatus();

        if (currentStatus == FlowExecutionStatus.WARM_TRANSFER_PENDING
                || currentStatus == FlowExecutionStatus.WAITING_FOR_AI
                || currentStatus == FlowExecutionStatus.WAITING_FOR_API
                || currentStatus == FlowExecutionStatus.WAITING_FOR_TIMER) {

            log.warn(
                    "Caller input received while Flow is waiting for an external response. " +
                            "executionPublicId={}, status={}",
                    execution.getPublicId(),
                    currentStatus
            );

            Map<String, Object> waitingContext =
                    flowContextService.readContext(
                            execution.getContextData()
                    );

            FlowNode waitingNode =
                    findCurrentNode(execution);

            return FlowExecutionResult.builder()
                    .executionPublicId(execution.getPublicId())
                    .status(currentStatus)
                    .currentNodeKey(waitingNode.getNodeKey())
                    .currentNodeType(waitingNode.getNodeType().name())
                    .outputText(null)
                    .action(
                            currentStatus == FlowExecutionStatus.WAITING_FOR_AI
                                    ? "WAIT_FOR_AI"
                                    : currentStatus == FlowExecutionStatus.WAITING_FOR_API
                                    ? "WAIT_FOR_API"
                                    : "WAIT_FOR_TIMER"
                    )
                    .waitingForInput(false)
                    .waitingForAi(
                            currentStatus == FlowExecutionStatus.WAITING_FOR_AI
                    )
                    .waitingForApi(
                            currentStatus == FlowExecutionStatus.WAITING_FOR_API
                    )
                    .waitingForTimer(
                            currentStatus == FlowExecutionStatus.WAITING_FOR_TIMER
                    )
                    .transferred(false)
                    .completed(false)
                    .context(waitingContext)
                    .build();
        }

        Map<String, Object> context =
                flowContextService.readContext(
                        execution.getContextData()
                );

        mergeRequestContext(
                context,
                request.getContext()
        );

        // Store the latest caller transcript in Flow context.
// AI_RESPONSE and KNOWLEDGE_BASE nodes use {{transcript}}.
        String incomingTranscript = request.getUserInput();

        if (incomingTranscript != null
                && !incomingTranscript.isBlank()) {

            String normalizedTranscript = incomingTranscript.trim();

            context.put(
                    FlowExecutionContextKeys.TRANSCRIPT,
                    normalizedTranscript
            );

            context.put(
                    "lastTranscript",
                    normalizedTranscript
            );

            context.put(
                    "lastUserInput",
                    normalizedTranscript
            );

            log.info(
                    "Caller transcript added to Flow context. " +
                            "executionPublicId={}, transcriptLength={}",
                    execution.getPublicId(),
                    normalizedTranscript.length()
            );
        }


        FlowNode currentWaitingNode = findCurrentNode(execution);

        log.info(
                "Processing caller input for Flow. " +
                        "executionPublicId={}, callId={}, status={}, " +
                        "currentNodeKey={}, currentNodeType={}, transcriptLength={}, " +
                        "waitingVariable={}, multiFieldWaiting={}",
                execution.getPublicId(),
                context.get(FlowExecutionContextKeys.CALL_ID),
                execution.getStatus(),
                currentWaitingNode.getNodeKey(),
                currentWaitingNode.getNodeType(),
                request.getUserInput() == null ? 0 : request.getUserInput().length(),
                context.get(FlowExecutionContextKeys.WAITING_VARIABLE),
                context.containsKey(
                        FlowExecutionContextKeys.WAITING_INPUT_FIELDS
                )
        );


        boolean multiFieldInput =
                context.containsKey(
                        FlowExecutionContextKeys.WAITING_INPUT_FIELDS
                );

        if (multiFieldInput) {

            FlowExecutionResult multiFieldResult =
                    processMultiFieldUserInput(
                            execution,
                            request.getUserInput(),
                            context
                    );

            if (multiFieldResult != null) {
                return multiFieldResult;
            }

        } else {

            FlowExecutionResult singleFieldResult =
                    processUserInput(
                            execution,
                            request.getUserInput(),
                            context
                    );

            if (singleFieldResult != null) {
                return singleFieldResult;
            }
        }

        FlowNode currentNode =
                findCurrentNode(
                        execution
                );

        if (isWaitingStatus(
                execution.getStatus()
        )) {

            clearWaitingStatus(
                    execution,
                    context
            );

            FlowNode nextNode =
                    resolveNextNode(
                            currentNode,
                            context
                    );

            return executeFromNode(
                    execution,
                    nextNode,
                    context
            );
        }

        execution.setStatus(
                FlowExecutionStatus.RUNNING
        );

        persistContext(
                execution,
                context
        );

        return executeFromNode(
                execution,
                currentNode,
                context
        );
    }

    // =========================================================
    // API CONTINUATION
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    public FlowExecutionResult continueWithApiResponse(
            ContinueApiResponseRequest request) {

        log.info(
                "Continuing Flow execution with API response. " +
                        "executionPublicId={}",
                request.getExecutionPublicId()
        );

        FlowExecution execution =
                findExecution(
                        request.getExecutionPublicId()
                );

        validateWaitingStatus(
                execution,
                FlowExecutionStatus.WAITING_FOR_API,
                "API"
        );

        Map<String, Object> context =
                flowContextService.readContext(
                        execution.getContextData()
                );

        storeResponse(
                context,
                FlowExecutionContextKeys.WAITING_API_VARIABLE,
                request.getResponse(),
                "lastApiResponse"
        );

        mergeRequestContext(
                context,
                request.getContext()
        );

        clearApiWaitingContext(
                context
        );

        execution.setStatus(
                FlowExecutionStatus.RUNNING
        );

        persistContext(
                execution,
                context
        );

        FlowNode currentNode =
                findCurrentNode(
                        execution
                );

        FlowNode nextNode =
                resolveNextNode(
                        currentNode,
                        context
                );

        return executeFromNode(
                execution,
                nextNode,
                context
        );
    }

    // =========================================================
    // AI CONTINUATION
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    public FlowExecutionResult continueWithAiResponse(
            ContinueAiResponseRequest request) {

        log.info(
                "Continuing Flow execution with AI response. " +
                        "executionPublicId={}",
                request.getExecutionPublicId()
        );

        FlowExecution execution =
                findExecution(
                        request.getExecutionPublicId()
                );

        validateWaitingStatus(
                execution,
                FlowExecutionStatus.WAITING_FOR_AI,
                "AI"
        );

        Map<String, Object> context =
                flowContextService.readContext(
                        execution.getContextData()
                );

        storeResponse(
                context,
                FlowExecutionContextKeys.WAITING_AI_VARIABLE,
                request.getResponse(),
                "lastAiResponse"
        );

// Extract structured complaint fields when the AI response
// contains the complaint classification JSON.
        storeComplaintFields(
                context,
                request.getResponse()
        );

        mergeRequestContext(
                context,
                request.getContext()
        );

        clearAiWaitingContext(
                context
        );

        execution.setStatus(
                FlowExecutionStatus.RUNNING
        );

        persistContext(
                execution,
                context
        );

        FlowNode currentNode =
                findCurrentNode(
                        execution
                );

        FlowNode nextNode =
                resolveNextNode(
                        currentNode,
                        context
                );

        return executeFromNode(
                execution,
                nextNode,
                context
        );
    }

    // =========================================================
    // RUNTIME
    // =========================================================

    /**
     * Delegates actual node execution to the runtime service.
     *
     * @param execution current execution
     * @param node node to execute
     * @param context execution context
     * @return execution result
     */
    private FlowExecutionResult executeFromNode(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> context) {

        if (node == null) {

            log.error(
                    "Cannot continue Flow because next node is null. " +
                            "executionPublicId={}",
                    execution.getPublicId()
            );

            throw new ResourceNotFoundException(
                    FlowMessages.NODE_NOT_FOUND
            );
        }

        log.debug(
                "Delegating Flow node execution to runtime service. " +
                        "executionPublicId={}, nodeKey={}, nodeType={}",
                execution.getPublicId(),
                node.getNodeKey(),
                node.getNodeType()
        );

        return runtimeService.execute(
                execution,
                node,
                context
        );
    }

    // =========================================================
    // TRANSITION
    // =========================================================

    /**
     * Resolves the next node after a waiting state has been
     * completed.
     *
     * <p>
     * The selected output port is read from the execution
     * context. If no explicit port was selected, the default
     * transition mechanism is used.
     * </p>
     */
    private FlowNode resolveNextNode(
            FlowNode currentNode,
            Map<String, Object> context) {

        if (currentNode == null) {

            throw new ResourceNotFoundException(
                    FlowMessages.NODE_NOT_FOUND
            );
        }

        String outputPort =
                getSelectedOutputPort(
                        context
                );

        if (outputPort == null) {

            log.debug(
                    "Resolving default transition after waiting state. " +
                            "nodeKey={}",
                    currentNode.getNodeKey()
            );

            return transitionService.getNextNode(
                    currentNode,
                    context
            );
        }

        log.debug(
                "Resolving port-aware transition after waiting state. " +
                        "nodeKey={}, outputPort={}",
                currentNode.getNodeKey(),
                outputPort
        );

        FlowNode nextNode =
                transitionService.getNextNode(
                        currentNode,
                        outputPort,
                        context
                );

        context.remove(
                FlowExecutionContextKeys
                        .SELECTED_OUTPUT_PORT
        );

        return nextNode;
    }

    private String getSelectedOutputPort(
            Map<String, Object> context) {

        Object value =
                context.get(
                        FlowExecutionContextKeys
                                .SELECTED_OUTPUT_PORT
                );

        if (value == null) {
            return null;
        }

        String outputPort =
                String.valueOf(
                        value
                ).trim();

        return outputPort.isBlank()
                ? null
                : outputPort;
    }

    // =========================================================
    // INPUT
    // =========================================================

    /**
     * Stores incoming user input in the execution context.
     */


    private FlowExecutionResult processUserInput(
            FlowExecution execution,
            String userInput,
            Map<String, Object> context) {

        Object waitingVariable =
                context.get(FlowExecutionContextKeys.WAITING_VARIABLE);

        if (userInput == null || userInput.isBlank()) {

            if (waitingVariable == null) {
                return null;
            }

            Object promptObject =
                    context.get(FlowExecutionContextKeys.WAITING_INPUT_PROMPT);

            String prompt = promptObject == null
                    ? "Please provide your response."
                    : String.valueOf(promptObject);

            log.warn(
                    "Empty single-field USER_INPUT received. " +
                            "executionPublicId={}, variable={}",
                    execution.getPublicId(),
                    waitingVariable
            );

            return buildSingleFieldWaitResult(
                    execution,
                    context,
                    "I did not receive that information. " + prompt
            );
        }

        String normalizedInput = userInput.trim();

        context.put(
                "lastUserInput",
                normalizedInput
        );

        if (waitingVariable == null) {

            log.debug(
                    "No single-field USER_INPUT variable configured. " +
                            "Input remains available in lastUserInput."
            );

            return null;
        }

        String variableName = String.valueOf(waitingVariable).trim();

        if (variableName.isBlank()) {
            throw new IllegalStateException(
                    "USER_INPUT waiting variable is blank."
            );
        }

        context.put(
                variableName,
                normalizedInput
        );

        context.remove(
                FlowExecutionContextKeys.WAITING_VARIABLE
        );

        context.remove(
                FlowExecutionContextKeys.WAITING_INPUT_PROMPT
        );

        log.info(
                "Single-field USER_INPUT accepted. " +
                        "executionPublicId={}, variable={}, valueLength={}",
                execution.getPublicId(),
                variableName,
                normalizedInput.length()
        );

        return null;
    }



    private FlowExecutionResult buildSingleFieldWaitResult(
            FlowExecution execution,
            Map<String, Object> context,
            String outputText) {

        execution.setStatus(
                FlowExecutionStatus.WAITING_FOR_INPUT
        );

        persistContext(
                execution,
                context
        );

        FlowNode currentNode =
                findCurrentNode(execution);

        return FlowExecutionResult.builder()
                .executionPublicId(execution.getPublicId())
                .status(FlowExecutionStatus.WAITING_FOR_INPUT)
                .currentNodeKey(currentNode.getNodeKey())
                .currentNodeType(currentNode.getNodeType().name())
                .outputText(outputText)
                .action("WAIT_FOR_INPUT")
                .waitingForInput(true)
                .waitingForAi(false)
                .waitingForApi(false)
                .waitingForTimer(false)
                .transferred(false)
                .completed(false)
                .context(context)
                .build();
    }



    // =========================================================
// MULTI-FIELD USER INPUT
// =========================================================

    @SuppressWarnings("unchecked")
    private FlowExecutionResult processMultiFieldUserInput(
            FlowExecution execution,
            String userInput,
            Map<String, Object> context) {

        Object fieldsObject = context.get(
                FlowExecutionContextKeys.WAITING_INPUT_FIELDS
        );

        Object indexObject = context.get(
                FlowExecutionContextKeys.WAITING_INPUT_INDEX
        );

        Object variableObject = context.get(
                FlowExecutionContextKeys.WAITING_INPUT_OBJECT
        );

        Object valuesObject = context.get(
                FlowExecutionContextKeys.WAITING_INPUT_VALUES
        );

        if (!(fieldsObject instanceof java.util.List<?> fields)
                || indexObject == null
                || variableObject == null) {
            throw new IllegalStateException(
                    "Multi-field USER_INPUT state is invalid."
            );
        }

        int currentIndex = Integer.parseInt(
                String.valueOf(indexObject)
        );

        if (currentIndex < 0 || currentIndex >= fields.size()) {
            throw new IllegalStateException(
                    "Invalid USER_INPUT field index."
            );
        }

        String inputVariable = String.valueOf(variableObject);

        Map<String, Object> collectedValues;

        if (valuesObject instanceof Map<?, ?> existingValues) {
            collectedValues = (Map<String, Object>) existingValues;
        } else {
            collectedValues = new java.util.LinkedHashMap<>();
        }

        Map<String, Object> currentField =
                (Map<String, Object>) fields.get(currentIndex);

        String fieldName = String.valueOf(
                currentField.get("name")
        );

        String question = String.valueOf(
                currentField.get("question")
        );

        boolean required = Boolean.parseBoolean(
                String.valueOf(
                        currentField.getOrDefault("required", true)
                )
        );

        String answer = userInput == null ? "" : userInput.trim();


        log.info(
                "USER_INPUT answer received. executionPublicId={}, " +
                        "inputVariable={}, field={}, fieldIndex={}, " +
                        "required={}, answerLength={}",
                execution.getPublicId(),
                inputVariable,
                fieldName,
                currentIndex,
                required,
                answer.length()
        );


        // Required field validation.
        if (answer.isBlank()) {
            if (required) {
                return buildMultiFieldWaitResult(
                        execution,
                        context,
                        "I did not receive that information. " + question
                );
            }
        } else {

            // Field-specific validation.
            String validation = String.valueOf(
                    currentField.getOrDefault("validation", "")
            );

            if ("INDIAN_MOBILE".equalsIgnoreCase(validation)) {

                String normalizedMobile =
                        normalizeIndianMobile(answer);

                if (normalizedMobile == null) {
                    return buildMultiFieldWaitResult(
                            execution,
                            context,
                            "Please provide a valid ten-digit Indian mobile number. "
                                    + question
                    );
                }

                answer = normalizedMobile;
            }


            collectedValues.put(fieldName, answer);

            context.put(
                    FlowExecutionContextKeys.WAITING_INPUT_VALUES,
                    collectedValues
            );

            log.info(
                    "USER_INPUT field value saved. executionPublicId={}, " +
                            "field={}, collectedFieldCount={}",
                    execution.getPublicId(),
                    fieldName,
                    collectedValues.size()
            );

        }

        int nextIndex = currentIndex + 1;

        // More fields remain.
        if (nextIndex < fields.size()) {

            context.put(
                    FlowExecutionContextKeys.WAITING_INPUT_INDEX,
                    nextIndex
            );

            context.put(
                    FlowExecutionContextKeys.WAITING_INPUT_VALUES,
                    collectedValues
            );

            Map<String, Object> nextField =
                    (Map<String, Object>) fields.get(nextIndex);

            String nextQuestion = String.valueOf(
                    nextField.get("question")
            );

            log.info(
                    "USER_INPUT field accepted. executionPublicId={}, "
                            + "field={}, nextIndex={}",
                    execution.getPublicId(),
                    fieldName,
                    nextIndex
            );

            return buildMultiFieldWaitResult(
                    execution,
                    context,
                    nextQuestion
            );
        }

        // All fields collected.
        context.put(inputVariable, collectedValues);


        log.info(
                "All USER_INPUT fields collected. executionPublicId={}, " +
                        "inputVariable={}, collectedFields={}",
                execution.getPublicId(),
                inputVariable,
                collectedValues.keySet()
        );


        context.remove(
                FlowExecutionContextKeys.WAITING_INPUT_FIELDS
        );
        context.remove(
                FlowExecutionContextKeys.WAITING_INPUT_INDEX
        );
        context.remove(
                FlowExecutionContextKeys.WAITING_INPUT_OBJECT
        );
        context.remove(
                FlowExecutionContextKeys.WAITING_INPUT_VALUES
        );

        log.info(
                "Multi-field USER_INPUT completed. executionPublicId={}, "
                        + "inputVariable={}, fieldCount={}",
                execution.getPublicId(),
                inputVariable,
                collectedValues.size()
        );

        return null;
    }

    private String normalizeIndianMobile(String mobile) {

        if (mobile == null || mobile.isBlank()) {
            return null;
        }

        String value = mobile.trim();

        // Allow common spoken/displayed number formatting.
        value = value.replaceAll("[\\s()-]", "");

        if (value.startsWith("+91")) {
            value = value.substring(3);
        } else if (value.startsWith("91") && value.length() == 12) {
            value = value.substring(2);
        }

        // Indian mobile numbers start with 6, 7, 8 or 9.
        if (!value.matches("[6-9][0-9]{9}")) {
            return null;
        }

        return value;
    }


    private FlowExecutionResult buildMultiFieldWaitResult(
            FlowExecution execution,
            Map<String, Object> context,
            String outputText) {

        execution.setStatus(
                FlowExecutionStatus.WAITING_FOR_INPUT
        );

        persistContext(
                execution,
                context
        );

        FlowNode currentNode =
                findCurrentNode(execution);

        return FlowExecutionResult.builder()
                .executionPublicId(execution.getPublicId())
                .status(FlowExecutionStatus.WAITING_FOR_INPUT)
                .currentNodeKey(currentNode.getNodeKey())
                .currentNodeType(currentNode.getNodeType().name())
                .outputText(outputText)
                .action("WAIT_FOR_INPUT")
                .waitingForInput(true)
                .waitingForAi(false)
                .waitingForApi(false)
                .waitingForTimer(false)
                .transferred(false)
                .completed(false)
                .context(context)
                .build();
    }

    // =========================================================
    // EXTERNAL RESPONSE
    // =========================================================

    /**
     * Stores an external response in its configured context
     * variable and in the last-response variable.
     */
    private void storeResponse(
            Map<String, Object> context,
            String waitingVariableKey,
            Object response,
            String lastResponseKey) {

        Object waitingVariable =
                context.get(
                        waitingVariableKey
                );

        if (waitingVariable != null) {

            String variableName =
                    String.valueOf(
                            waitingVariable
                    ).trim();

            if (!variableName.isBlank()) {

                context.put(
                        variableName,
                        response
                );
            }
        }

        context.put(
                lastResponseKey,
                response
        );
    }

    // =========================================================
    // CONTEXT
    // =========================================================

    private void mergeRequestContext(
            Map<String, Object> context,
            Map<String, Object> requestContext) {

        if (requestContext == null
                || requestContext.isEmpty()) {

            return;
        }

        context.putAll(
                requestContext
        );

        log.debug(
                "Merged request context into Flow execution. " +
                        "entryCount={}",
                requestContext.size()
        );
    }

    private void clearApiWaitingContext(
            Map<String, Object> context) {

        context.remove(
                FlowExecutionContextKeys
                        .WAITING_API_VARIABLE
        );

        context.remove(
                FlowExecutionContextKeys
                        .API_REQUEST
        );
    }

    private void clearAiWaitingContext(
            Map<String, Object> context) {

        context.remove(
                FlowExecutionContextKeys
                        .WAITING_AI_VARIABLE
        );

        context.remove(
                FlowExecutionContextKeys
                        .AI_PROMPT
        );
    }

    private void persistContext(
            FlowExecution execution,
            Map<String, Object> context) {

        execution.setContextData(
                flowContextService.writeContext(
                        context
                )
        );

        executionRepository.save(
                execution
        );
    }

    // =========================================================
    // EXECUTION LOOKUP
    // =========================================================

    private FlowExecution findExecution(
            String executionPublicId) {

        return executionRepository
                .findByPublicIdForUpdate(
                        executionPublicId
                )
                .orElseThrow(() -> {

                    log.warn(
                            "Flow execution not found. " +
                                    "executionPublicId={}",
                            executionPublicId
                    );

                    return new ResourceNotFoundException(
                            FlowMessages.EXECUTION_NOT_FOUND
                    );
                });
    }

    private FlowNode findCurrentNode(
            FlowExecution execution) {

        if (execution.getCurrentNodeId() == null) {

            log.error(
                    "Current node ID is missing. " +
                            "executionPublicId={}",
                    execution.getPublicId()
            );

            throw new ResourceNotFoundException(
                    FlowMessages.NODE_NOT_FOUND
            );
        }

        return nodeRepository
                .findById(
                        execution.getCurrentNodeId()
                )
                .orElseThrow(() -> {

                    log.error(
                            "Current Flow node not found. " +
                                    "executionPublicId={}, nodeId={}",
                            execution.getPublicId(),
                            execution.getCurrentNodeId()
                    );

                    return new ResourceNotFoundException(
                            FlowMessages.NODE_NOT_FOUND
                    );
                });
    }

    // =========================================================
    // STATE VALIDATION
    // =========================================================

    private void validateExecutionState(
            FlowExecution execution) {

        FlowExecutionStatus status =
                execution.getStatus();

        if (status
                == FlowExecutionStatus.COMPLETED) {

            throw new IllegalStateException(
                    "Flow execution is already completed."
            );
        }

        if (status
                == FlowExecutionStatus.CANCELLED) {

            throw new IllegalStateException(
                    "Flow execution is cancelled."
            );
        }

        if (status
                == FlowExecutionStatus.TRANSFERRED) {

            throw new IllegalStateException(
                    "Flow execution has already been transferred."
            );
        }
    }

    private void validateWaitingStatus(
            FlowExecution execution,
            FlowExecutionStatus expectedStatus,
            String responseType) {

        if (execution.getStatus()
                == expectedStatus) {

            return;
        }

        log.warn(
                "Invalid Flow continuation state. " +
                        "executionPublicId={}, expected={}, actual={}",
                execution.getPublicId(),
                expectedStatus,
                execution.getStatus()
        );

        throw new IllegalStateException(
                "Flow execution is not waiting for "
                        + responseType
                        + " response."
        );
    }

    private boolean isWaitingStatus(
            FlowExecutionStatus status) {

        return status
                == FlowExecutionStatus.WAITING_FOR_INPUT;
    }

    private void clearWaitingStatus(
            FlowExecution execution,
            Map<String, Object> context) {

        execution.setStatus(
                FlowExecutionStatus.RUNNING
        );

        persistContext(
                execution,
                context
        );
    }

    @Override
    public FlowExecutionResult continueAfterWait(
            String executionPublicId) {

        log.info(
                "Attempting to resume Flow after WAIT. " +
                        "executionPublicId={}",
                executionPublicId
        );

        FlowExecution execution =
                findExecution(
                        executionPublicId
                );

        validateWaitingStatus(
                execution,
                FlowExecutionStatus.WAITING_FOR_TIMER,
                "timer"
        );

        Map<String, Object> context =
                flowContextService.readContext(
                        execution.getContextData()
                );

        Object resumeAtValue =
                context.get(
                        FlowExecutionContextKeys.WAIT_RESUME_AT
                );

        if (resumeAtValue == null) {

            log.error(
                    "WAIT resume timestamp missing. " +
                            "executionPublicId={}",
                    executionPublicId
            );

            throw new IllegalStateException(
                    FlowMessages.INVALID_CONFIGURATION
            );
        }

        LocalDateTime resumeAt;

        try {

            resumeAt =
                    LocalDateTime.parse(
                            String.valueOf(
                                    resumeAtValue
                            )
                    );

        } catch (Exception exception) {

            log.error(
                    "Invalid WAIT resume timestamp. " +
                            "executionPublicId={}, value={}",
                    executionPublicId,
                    resumeAtValue,
                    exception
            );

            throw new IllegalStateException(
                    FlowMessages.INVALID_CONFIGURATION,
                    exception
            );
        }

        if (LocalDateTime.now()
                .isBefore(resumeAt)) {

            log.debug(
                    "WAIT timer has not expired. " +
                            "executionPublicId={}, resumeAt={}",
                    executionPublicId,
                    resumeAt
            );

            throw new IllegalStateException(
                    "Flow WAIT timer has not expired."
            );
        }

        context.remove(
                FlowExecutionContextKeys.WAIT_RESUME_AT
        );

        context.remove(
                FlowExecutionContextKeys.WAIT_DURATION_SECONDS
        );

        context.remove(
                FlowExecutionContextKeys.WAIT_NODE_PUBLIC_ID
        );

        execution.setStatus(
                FlowExecutionStatus.RUNNING
        );

        persistContext(
                execution,
                context
        );

        FlowNode currentNode =
                findCurrentNode(
                        execution
                );

        FlowNode nextNode =
                resolveNextNode(
                        currentNode,
                        context
                );

        log.info(
                "WAIT timer expired. Continuing Flow. " +
                        "executionPublicId={}, currentNode={}, nextNode={}",
                executionPublicId,
                currentNode.getNodeKey(),
                nextNode.getNodeKey()
        );

        return executeFromNode(
                execution,
                nextNode,
                context
        );
    }

    private void storeComplaintFields(
            Map<String, Object> context,
            String aiResponse
    ) {
        if (aiResponse == null || aiResponse.isBlank()) {
            return;
        }

        try {
            String json = aiResponse.trim();

            // Remove optional Markdown JSON fences.
            json = json.replaceAll(
                    "(?s)^```(?:json)?\\s*",
                    ""
            ).replaceAll(
                    "(?s)\\s*```$",
                    ""
            ).trim();

            // Handle text surrounding a JSON object.
            int start = json.indexOf('{');
            int end = json.lastIndexOf('}');

            if (start < 0 || end <= start) {
                log.warn(
                        "AI response does not contain complaint JSON."
                );
                return;
            }

            json = json.substring(start, end + 1);

            JsonNode root = objectMapper.readTree(json);

            // Do not interpret unrelated AI JSON as a complaint.
            if (!root.has("complaintDepartment")) {
                return;
            }

            String department = getJsonText(
                    root,
                    "complaintDepartment"
            );

            String subject = getJsonText(
                    root,
                    "complaintSubject"
            );

            String description = getJsonText(
                    root,
                    "complaintDescription"
            );

            String summary = getJsonText(
                    root,
                    "complaintSummary"
            );

            if (department == null || department.isBlank()) {
                throw new IllegalArgumentException(
                        "AI complaintDepartment is missing."
                );
            }

            if (subject == null || subject.isBlank()) {
                throw new IllegalArgumentException(
                        "AI complaintSubject is missing."
                );
            }

            context.put("complaintDepartment", department.trim());
            context.put("complaintSubject", subject.trim());

            if (description != null && !description.isBlank()) {
                context.put(
                        "complaintDescription",
                        description.trim()
                );
            }

            if (summary != null && !summary.isBlank()) {
                context.put(
                        "complaintSummary",
                        summary.trim()
                );
            }

            log.info(
                    "Complaint fields extracted from AI response. department={}, subjectPresent={}, descriptionPresent={}, summaryPresent={}",
                    department,
                    subject != null,
                    description != null,
                    summary != null
            );

        } catch (Exception exception) {
            log.error(
                    "Failed to parse structured complaint fields from AI response.",
                    exception
            );

            throw new IllegalArgumentException(
                    "AI returned an invalid complaint classification response.",
                    exception
            );
        }
    }

    private String getJsonText(
            JsonNode root,
            String field
    ) {
        JsonNode value = root.get(field);

        if (value == null || value.isNull()) {
            return null;
        }

        return value.asText();
    }
}