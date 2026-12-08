package com.infinitio.aivoiceplatform.flow.service.impl;

import com.infinitio.aivoiceplatform.exception.ResourceNotFoundException;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionContextKeys;
import com.infinitio.aivoiceplatform.flow.constant.FlowMessages;
import com.infinitio.aivoiceplatform.flow.dto.response.FlowExecutionResult;
import com.infinitio.aivoiceplatform.flow.dto.response.FlowNodeExecutionResult;
import com.infinitio.aivoiceplatform.flow.entity.FlowExecution;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;
import com.infinitio.aivoiceplatform.flow.service.FlowExecutionRuntimeService;
import com.infinitio.aivoiceplatform.flow.service.FlowNodeExecutionService;
import com.infinitio.aivoiceplatform.flow.service.FlowResultService;
import com.infinitio.aivoiceplatform.flow.service.FlowTransitionService;
import com.infinitio.aivoiceplatform.telephony.dto.request.TransferCallRequestDto;
import com.infinitio.aivoiceplatform.telephony.service.TelephonyTransferExecutionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.infinitio.aivoiceplatform.complaint.constant.ComplaintPriority;
import com.infinitio.aivoiceplatform.complaint.dto.request.CreateCallComplaintRequest;
import com.infinitio.aivoiceplatform.complaint.entity.Complaint;
import com.infinitio.aivoiceplatform.complaint.service.ComplaintService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.infinitio.aivoiceplatform.call.entity.Call;
import com.infinitio.aivoiceplatform.call.repository.CallRepository;

import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.NOT_DELETED;
import java.util.Map;

/**
 * Default Flow runtime execution implementation.
 *
 * <p>
 * Executes one node at a time and follows immediate transitions
 * iteratively. Waiting, completed and transferred states stop
 * execution and are converted into the public execution result.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class FlowExecutionRuntimeServiceImpl
        implements FlowExecutionRuntimeService {

    /**
     * Maximum number of immediate node executions allowed
     * during one runtime call.
     *
     * <p>
     * This protects the application from an accidental cyclic
     * Flow causing an endless runtime loop.
     * </p>
     */
    private static final int MAX_RUNTIME_STEPS = 500;

    private final FlowNodeExecutionService nodeExecutionService;

    private final FlowTransitionService transitionService;

    private final FlowResultService resultService;

    private final TelephonyTransferExecutionService
            telephonyTransferExecutionService;

    private final ComplaintService complaintService;

    private final CallRepository callRepository;

    /**
     * {@inheritDoc}
     */
    @Override
    public FlowExecutionResult execute(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> context) {

        validateArguments(
                execution,
                node,
                context
        );

        FlowNode currentNode =
                node;

        int runtimeSteps = 0;

        while (currentNode != null) {

            runtimeSteps++;

            if (runtimeSteps > MAX_RUNTIME_STEPS) {

                log.error(
                        "Maximum Flow runtime steps exceeded. " +
                                "executionPublicId={}, maxSteps={}",
                        execution.getPublicId(),
                        MAX_RUNTIME_STEPS
                );

                throw new IllegalStateException(
                        FlowMessages.EXECUTION_FAILED
                );
            }

            log.info(
                    "Executing Flow runtime node. " +
                            "executionPublicId={}, nodeKey={}, " +
                            "nodeType={}, step={}",
                    execution.getPublicId(),
                    currentNode.getNodeKey(),
                    currentNode.getNodeType(),
                    runtimeSteps
            );

            FlowNodeExecutionResult nodeResult =
                    nodeExecutionService.execute(
                            execution,
                            currentNode,
                            context
                    );

            executeTransferIfRequired(
                    nodeResult,
                    context,
                    execution
            );

            validateNodeResult(
                    nodeResult,
                    execution,
                    currentNode
            );

            if (shouldStop(
                    nodeResult
            )) {

                log.info(
                        "Flow runtime stopped at node. " +
                                "executionPublicId={}, nodeKey={}, " +
                                "waiting={}, completed={}, transferred={}",
                        execution.getPublicId(),
                        currentNode.getNodeKey(),
                        nodeResult.isWaiting(),
                        nodeResult.isCompleted(),
                        nodeResult.isTransferred()
                );

                return resultService.buildResult(
                        execution,
                        currentNode,
                        nodeResult
                );
            }

            String outputPort =
                    getSelectedOutputPort(
                            context
                    );

            FlowNode nextNode =
                    resolveNextNode(
                            currentNode,
                            outputPort,
                            context
                    );

            clearSelectedOutputPort(
                    context
            );

            currentNode =
                    nextNode;
        }

        log.error(
                "Flow runtime reached a null next node. " +
                        "executionPublicId={}",
                execution.getPublicId()
        );

        throw new ResourceNotFoundException(
                FlowMessages.INVALID_TRANSITION
        );
    }

    // =========================================================
    // VALIDATION
    // =========================================================

    private void validateArguments(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> context) {

        if (execution == null) {

            throw new IllegalArgumentException(
                    "Flow execution cannot be null."
            );
        }

        if (node == null) {

            throw new ResourceNotFoundException(
                    FlowMessages.NODE_NOT_FOUND
            );
        }

        if (context == null) {

            throw new IllegalArgumentException(
                    "Flow execution context cannot be null."
            );
        }
    }

    private void validateNodeResult(
            FlowNodeExecutionResult result,
            FlowExecution execution,
            FlowNode node) {

        if (result != null) {
            return;
        }

        log.error(
                "Flow node returned null execution result. " +
                        "executionPublicId={}, nodeKey={}",
                execution.getPublicId(),
                node.getNodeKey()
        );

        throw new IllegalStateException(
                FlowMessages.EXECUTION_FAILED
        );
    }

    private boolean shouldStop(
            FlowNodeExecutionResult result) {

        return result.isWaiting()
                || result.isCompleted()
                || result.isTransferred()
                || result.isWarmTransferPending();
    }

    // =========================================================
    // TRANSITION
    // =========================================================

    private FlowNode resolveNextNode(
            FlowNode currentNode,
            String outputPort,
            Map<String, Object> context) {

        if (outputPort == null
                || outputPort.isBlank()) {

            log.debug(
                    "Resolving default Flow transition. " +
                            "nodeKey={}",
                    currentNode.getNodeKey()
            );

            return transitionService.getNextNode(
                    currentNode,
                    context
            );
        }

        log.debug(
                "Resolving port-aware Flow transition. " +
                        "nodeKey={}, outputPort={}",
                currentNode.getNodeKey(),
                outputPort
        );

        return transitionService.getNextNode(
                currentNode,
                outputPort,
                context
        );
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

    private void clearSelectedOutputPort(
            Map<String, Object> context) {

        context.remove(
                FlowExecutionContextKeys
                        .SELECTED_OUTPUT_PORT
        );
    }

    /**
     * Executes the provider-level transfer when the current Flow
     * node has produced a transfer result.
     *
     * <p>
     * The Flow node remains responsible for generating the
     * provider-neutral transfer instruction. This method converts
     * that instruction into a provider request and delegates the
     * actual telephony operation to the provider execution service.
     * </p>
     *
     * @param nodeResult Flow node execution result
     * @param context Flow runtime context
     * @param execution current Flow execution
     */

    /**
     * Executes a transfer when the Flow runtime produces a transfer result.
     *
     * <p>
     * The Flow module prepares provider-independent transfer settings.
     * The telephony execution service persists the settings and delegates
     * the transfer operation to the selected provider.
     * </p>
     *
     * @param nodeResult Flow node execution result
     * @param context Flow runtime context
     * @param execution current Flow execution
     */

    private void executeTransferIfRequired(
            FlowNodeExecutionResult nodeResult,
            Map<String, Object> context,
            FlowExecution execution) {

        if (nodeResult == null
                || (!nodeResult.isTransferred()
                && !nodeResult.isWarmTransferPending())) {
            return;
        }

        String providerCode = resolveContextValue(
                context,
                FlowExecutionContextKeys.TELEPHONY_PROVIDER
        );

        String providerCallId = resolveContextValue(
                context,
                FlowExecutionContextKeys.PROVIDER_CALL_ID
        );

        /*
         * Recover missing telephony details from the persisted Call.
         * This also supports Flow executions created before the context fix.
         */
        if (providerCode == null || providerCallId == null) {

            String applicationCallId = execution.getCallPublicId();

            if (applicationCallId == null || applicationCallId.isBlank()) {
                applicationCallId = resolveContextValue(
                        context,
                        FlowExecutionContextKeys.CALL_ID
                );
            }

            if (applicationCallId == null || applicationCallId.isBlank()) {
                throw new IllegalStateException(
                        "Application call ID is missing. "
                                + "Cannot recover telephony transfer context."
                );
            }

            Call call = callRepository
                    .findByPublicIdAndIsDeleted(
                            applicationCallId,
                            NOT_DELETED
                    )
                    .orElse(null);

            if (call == null) {
                throw new ResourceNotFoundException(
                        "Call not found while recovering transfer context: "
                                + applicationCallId
                );
            }

            if (providerCode == null) {
                providerCode = call.getProvider();
            }

            if (providerCallId == null) {
                providerCallId = call.getProviderCallId();
            }

            if (providerCode == null || providerCode.isBlank()
                    || providerCallId == null || providerCallId.isBlank()) {
                throw new IllegalStateException(
                        "Telephony provider or provider call ID is missing "
                                + "in the persisted Call record."
                );
            }

            context.put(
                    FlowExecutionContextKeys.TELEPHONY_PROVIDER,
                    providerCode
            );

            context.put(
                    FlowExecutionContextKeys.PROVIDER_CALL_ID,
                    providerCallId
            );

            log.info(
                    "Telephony transfer context recovered from Call record. "
                            + "callId={}, provider={}, providerCallIdPresent={}",
                    applicationCallId,
                    providerCode,
                    true
            );
        }

        String destination = resolveContextValue(
                context,
                FlowExecutionContextKeys.TRANSFER_DESTINATION
        );

        String transferMode = resolveContextValue(
                context,
                "transferMode"
        );

        String fallbackStrategy = resolveContextValue(
                context,
                "fallbackStrategy"
        );

        String fallbackDestination = resolveContextValue(
                context,
                "fallbackDestination"
        );

        String fallbackMessage = resolveContextValue(
                context,
                "fallbackMessage"
        );

        boolean warmTransfer =
                "WARM".equalsIgnoreCase(transferMode);

        /*
         * WARM TRANSFER:
         * Create complaint, assign supervisor and resolve
         * supervisor's mobile number as transfer destination.
         */
        if (warmTransfer) {

            String callPublicId = execution.getCallPublicId();

            if (callPublicId == null || callPublicId.isBlank()) {
                callPublicId = resolveContextValue(
                        context,
                        FlowExecutionContextKeys.CALL_ID
                );
            }

            if (callPublicId == null || callPublicId.isBlank()) {
                throw new IllegalStateException(
                        "Application call ID is missing for WARM transfer."
                );
            }

            String department = resolveContextValue(
                    context, "complaintDepartment");

            String subject = resolveContextValue(
                    context, "complaintSubject");

            if ("HUMAN_SUPPORT".equalsIgnoreCase(department)) {
                log.warn(
                        "Invalid complaint department HUMAN_SUPPORT. " +
                                "The flow must preserve the original issue department. " +
                                "callId={}, department={}",
                        callPublicId,
                        department
                );

                throw new IllegalStateException(
                        "Invalid complaint department. " +
                                "Expected the original issue department, such as TECHNICAL_SUPPORT."
                );
            }

            if (department == null || subject == null) {
                throw new IllegalStateException(
                        "Complaint department and subject are required."
                );
            }

            log.info(
                    "Creating transfer complaint. callId={}, department={}, subject={}",
                    callPublicId,
                    department,
                    subject
            );

            CreateCallComplaintRequest complaintRequest =
                    new CreateCallComplaintRequest();

            complaintRequest.setCallId(callPublicId);
            complaintRequest.setDepartment(department);
            complaintRequest.setSubject(subject);

            complaintRequest.setDescription(
                    resolveContextValue(context, "complaintDescription")
            );

            complaintRequest.setConversationSummary(
                    resolveContextValue(context, "complaintSummary")
            );

            complaintRequest.setCustomerName(
                    resolveContextValue(context, "customerName")
            );

            complaintRequest.setCustomerMobile(
                    resolveContextValue(context, "customerMobile")
            );

            String priority = resolveContextValue(
                    context, "complaintPriority");

            if (priority != null) {
                try {
                    complaintRequest.setPriority(
                            ComplaintPriority.valueOf(
                                    priority.trim().toUpperCase()
                            )
                    );
                } catch (IllegalArgumentException exception) {
                    throw new IllegalArgumentException(
                            "Invalid complaint priority: " + priority
                    );
                }
            }

            /*
             * Retrieve the complete customer input object
             * collected by the Stage 1 multi-field Input node.
             */
            String inputsVariable = resolveContextValue(
                    context, "customerInputsVariable");

            if (inputsVariable != null) {

                Object inputs = context.get(inputsVariable);

                if (inputs instanceof Map<?, ?> inputMap) {

                    Map<String, Object> customerInputs =
                            new java.util.LinkedHashMap<>();

                    inputMap.forEach((key, value) ->
                            customerInputs.put(
                                    String.valueOf(key),
                                    value
                            )
                    );

                    complaintRequest.setCustomerInputs(customerInputs);
                }
            }

            /*
             * Create complaint and perform department round-robin.
             */
            Complaint complaint =
                    complaintService.createFromCall(complaintRequest);

            if (complaint.getAssignedSupervisor() == null) {

                if ("HANGUP".equalsIgnoreCase(fallbackStrategy)) {

                    log.warn(
                            "No supervisor assigned for WARM transfer. " +
                                    "Continuing with Exotel HANGUP fallback. " +
                                    "executionPublicId={}, complaintNumber={}, department={}",
                            execution.getPublicId(),
                            complaint.getComplaintNumber(),
                            complaint.getDepartment()
                    );

                    destination = null;

                } else {

                    throw new IllegalStateException(
                            "No supervisor was assigned and no HANGUP fallback is configured."
                    );
                }

            } else {

                String supervisorMobile =
                        complaint.getAssignedSupervisor().getMobileNumber();

                if (supervisorMobile == null || supervisorMobile.isBlank()) {

                    if ("HANGUP".equalsIgnoreCase(fallbackStrategy)) {

                        log.warn(
                                "Assigned supervisor has no mobile number. " +
                                        "Continuing with Exotel HANGUP fallback. " +
                                        "executionPublicId={}, supervisor={}",
                                execution.getPublicId(),
                                complaint.getAssignedSupervisor().getPublicId()
                        );

                        destination = null;

                    } else {

                        throw new IllegalStateException(
                                "Assigned supervisor has no mobile number."
                        );
                    }

                } else {

                    destination = supervisorMobile.trim();

                    context.put(
                            "assignedSupervisorPublicId",
                            complaint.getAssignedSupervisor().getPublicId()
                    );

                    context.put(
                            "assignedSupervisorName",
                            complaint.getAssignedSupervisor().getFullName()
                    );

                    log.info(
                            "Warm transfer supervisor assigned. executionPublicId={}, " +
                                    "complaintNumber={}, supervisor={}, destination={}",
                            execution.getPublicId(),
                            complaint.getComplaintNumber(),
                            complaint.getAssignedSupervisor().getFullName(),
                            destination
                    );
                }
            }

            context.put(
                    "complaintPublicId",
                    complaint.getPublicId()
            );

            context.put(
                    "complaintNumber",
                    complaint.getComplaintNumber()
            );

            context.put(
                    "complaintDepartment",
                    complaint.getDepartment()
            );

            context.put(
                    "complaintSubject",
                    complaint.getSubject()
            );

            context.put(
                    "complaintSummary",
                    complaint.getConversationSummary()
            );

            context.put(
                    "complaintCustomerName",
                    complaint.getCustomerName()
            );

            context.put(
                    "complaintCustomerMobile",
                    complaint.getCustomerMobile()
            );

            if (complaint.getAssignedSupervisor() != null) {

                context.put(
                        "assignedSupervisorPublicId",
                        complaint.getAssignedSupervisor().getPublicId()
                );

                context.put(
                        "assignedSupervisorName",
                        complaint.getAssignedSupervisor().getFullName()
                );

            } else {

                context.remove("assignedSupervisorPublicId");
                context.remove("assignedSupervisorName");
            }

            context.put(
                    FlowExecutionContextKeys.TRANSFER_DESTINATION,
                    destination
            );

            log.info(
                    "Warm transfer complaint processed. executionPublicId={}, " +
                            "complaintNumber={}, supervisor={}",
                    execution.getPublicId(),
                    complaint.getComplaintNumber(),
                    complaint.getAssignedSupervisor() != null
                            ? complaint.getAssignedSupervisor().getFullName()
                            : "UNASSIGNED"
            );
        }

        boolean warmHangupFallback =
                "WARM".equalsIgnoreCase(transferMode)
                        && "HANGUP".equalsIgnoreCase(fallbackStrategy);

        if ((destination == null || destination.isBlank())
                && !warmHangupFallback) {

            throw new IllegalStateException(
                    "Transfer destination is missing."
            );
        }

        log.info(
                "Flow requested telephony transfer. executionPublicId={}, " +
                        "provider={}, providerCallId={}, mode={}",
                execution.getPublicId(),
                providerCode,
                providerCallId,
                transferMode
        );

        TransferCallRequestDto request =
                TransferCallRequestDto.builder()
                        .providerCallId(providerCallId)
                        .destination(destination)
                        .transferMode(transferMode)
                        .fallbackStrategy(fallbackStrategy)
                        .fallbackDestination(fallbackDestination)
                        .fallbackMessage(fallbackMessage)
                        .build();

        telephonyTransferExecutionService.executeTransfer(
                providerCode,
                request
        );

        log.info(
                "Flow transfer delegated. executionPublicId={}, mode={}, destination={}",
                execution.getPublicId(),
                transferMode,
                destination
        );
    }

    /**
     * Resolves a string value from the Flow runtime context.
     *
     * @param context Flow runtime context
     * @param key context key
     * @return resolved value or {@code null}
     */
    private String resolveContextValue(
            Map<String, Object> context,
            String key) {

        Object value =
                context.get(
                        key
                );

        if (value == null) {
            return null;
        }

        String resolved =
                String.valueOf(
                        value
                ).trim();

        return resolved.isBlank()
                ? null
                : resolved;
    }
}