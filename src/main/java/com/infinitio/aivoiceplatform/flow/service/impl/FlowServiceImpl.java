package com.infinitio.aivoiceplatform.flow.service.impl;
import com.infinitio.aivoiceplatform.exception.ResourceNotFoundException;
import com.infinitio.aivoiceplatform.flow.constant.FlowMessages;
import com.infinitio.aivoiceplatform.flow.dto.response.*;
import com.infinitio.aivoiceplatform.agent.entity.Agent;
import com.infinitio.aivoiceplatform.agent.validator.AgentValidator;
import com.infinitio.aivoiceplatform.auth.service.CurrentUserService;
import com.infinitio.aivoiceplatform.flow.constant.FlowStatus;
import com.infinitio.aivoiceplatform.flow.dto.request.AddFlowNodeRequest;
import com.infinitio.aivoiceplatform.flow.dto.request.CreateFlowRequest;
import com.infinitio.aivoiceplatform.flow.dto.request.UpdateFlowNodeRequest;
import com.infinitio.aivoiceplatform.flow.dto.request.UpdateFlowRequest;
import com.infinitio.aivoiceplatform.flow.entity.Flow;
import com.infinitio.aivoiceplatform.flow.mapper.FlowMapper;
import com.infinitio.aivoiceplatform.flow.repository.FlowRepository;
import com.infinitio.aivoiceplatform.flow.service.FlowEdgeService;
import com.infinitio.aivoiceplatform.flow.service.FlowNodeService;
import com.infinitio.aivoiceplatform.flow.service.FlowService;
import com.infinitio.aivoiceplatform.flow.validator.FlowGraphValidator;
import com.infinitio.aivoiceplatform.flow.validator.FlowValidator;
import com.infinitio.aivoiceplatform.flow.constant.FlowType;
import com.infinitio.aivoiceplatform.exception.ResourceNotFoundException;
import com.infinitio.aivoiceplatform.flow.dto.request.AddFlowEdgeRequest;
import com.infinitio.aivoiceplatform.flow.dto.request.AddFlowNodeRequest;
import com.infinitio.aivoiceplatform.flow.dto.request.SaveFlowEdgeRequest;
import com.infinitio.aivoiceplatform.flow.dto.request.SaveFlowNodeRequest;
import com.infinitio.aivoiceplatform.flow.dto.request.SaveFlowWorkspaceRequest;
import com.infinitio.aivoiceplatform.flow.dto.request.UpdateFlowNodeRequest;
import com.infinitio.aivoiceplatform.auth.service.TenantAccessService;

import java.util.*;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;
import com.infinitio.aivoiceplatform.flow.entity.FlowEdge;
import com.infinitio.aivoiceplatform.flow.repository.FlowNodeRepository;
import com.infinitio.aivoiceplatform.flow.repository.FlowEdgeRepository;

import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default implementation of Flow management operations.
 *
 * <p>
 * This service owns Flow-level lifecycle operations.
 * Node lifecycle operations are delegated to
 * {@link FlowNodeService}.
 * </p>
 *
 * <p>
 * Graph validation is delegated to
 * {@link FlowGraphValidator} before a Flow is activated.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class FlowServiceImpl
        implements FlowService {

    /**
     * Represents a soft-deleted Flow.
     */
    private static final Integer DELETED = 1;

    /**
     * Flow repository.
     */
    private final FlowRepository flowRepository;

    /**
     * Agent validator.
     */
    private final AgentValidator agentValidator;

    /**
     * Flow validator.
     */
    private final FlowValidator flowValidator;

    /**
     * Flow mapper.
     */
    private final FlowMapper flowMapper;

    /**
     * Node management service.
     */
    private final FlowNodeService flowNodeService;

    /**
     * Graph structure validator.
     */
    private final FlowGraphValidator flowGraphValidator;

    /**
     * Current authenticated user service.
     */
    private final TenantAccessService tenantAccessService;

    private final FlowEdgeService flowEdgeService;

    private final FlowNodeRepository flowNodeRepository;
    private final FlowEdgeRepository flowEdgeRepository;

    // =========================================================
    // CREATE FLOW
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    public FlowResponse create(
            CreateFlowRequest request) {

        log.info(
                "Creating Flow. agentPublicId={}, name={}",
                request.getAgentPublicId(),
                request.getName()
        );

        Agent agent =
                agentValidator.validateAndGet(
                        request.getAgentPublicId()
                );

        tenantAccessService.validateAgentAccess(
                agent
        );

        flowValidator.validateForCreate(
                request,
                agent
        );

        Flow flow =
                flowMapper.toEntity(
                        request
                );

        flow.setAgent(
                agent
        );

        int nextVersion =
                flowRepository.findAllByAgentIdAndIsDeleted(
                                agent.getId(),
                                0
                        ).stream()
                        .map(Flow::getVersion)
                        .filter(Objects::nonNull)
                        .max(Integer::compareTo)
                        .orElse(0) + 1;

        flow.setVersion(nextVersion);
        flow.setStatus(FlowStatus.DRAFT);
        flow.setIsActive(0);

        flow.setCreatedBy(
                tenantAccessService.getCurrentUserId()
        );

        Flow saved =
                flowRepository.save(
                        flow
                );

        log.info(
                "Flow created successfully. " +
                        "publicId={}, agentPublicId={}",
                saved.getPublicId(),
                agent.getPublicId()
        );

        return flowMapper.toResponse(
                saved
        );
    }

    // =========================================================
    // UPDATE FLOW
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    public FlowResponse update(
            UpdateFlowRequest request) {

        log.info(
                "Updating Flow. publicId={}",
                request.getPublicId()
        );

        /*
         * First resolve the existing Flow.
         */
        Flow flow =
                flowValidator.validateAndGet(
                        request.getPublicId()
                );

        /*
         * Validate access to the existing Flow.
         *
         * This prevents:
         *
         * Tenant A user
         *      ↓
         * Flow belonging to Tenant B
         */
        tenantAccessService.validateFlowAccess(
                flow
        );

        /*
         * Resolve the requested Agent.
         */
        Agent agent =
                agentValidator.validateAndGet(
                        request.getAgentPublicId()
                );

        /*
         * Validate access to the target Agent.
         *
         * This prevents moving a Flow from Tenant A
         * into an Agent belonging to Tenant B.
         */
        tenantAccessService.validateAgentAccess(
                agent
        );

        flowValidator.validateForUpdate(
                request,
                agent
        );

        flowMapper.updateEntity(
                request,
                flow
        );

        flow.setAgent(
                agent
        );

        flow.setUpdatedBy(
                tenantAccessService.getCurrentUserId()
        );

        Flow saved =
                flowRepository.save(
                        flow
                );

        log.info(
                "Flow updated successfully. " +
                        "publicId={}, agentPublicId={}",
                saved.getPublicId(),
                agent.getPublicId()
        );

        return flowMapper.toResponse(
                saved
        );
    }

    // =========================================================
    // GET FLOW
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public FlowResponse getByPublicId(
            String publicId) {

        log.debug(
                "Fetching Flow. publicId={}",
                publicId
        );

        Flow flow =
                flowValidator.validateAndGet(
                        publicId
                );

        tenantAccessService.validateFlowAccess(
                flow
        );

        return flowMapper.toResponse(
                flow
        );
    }

    // =========================================================
// GET COMPLETE FLOW DEFINITION
// =========================================================

    /**
     * {@inheritDoc}
     *
     * <p>
     * Retrieves the complete Flow definition required by the
     * Flow Builder, including Flow metadata, active nodes and
     * active edges.
     * </p>
     */
    @Override
    @Transactional(readOnly = true)
    public FlowDefinitionResponse getDefinition(
            String publicId) {

        log.debug(
                "Fetching complete Flow definition. publicId={}",
                publicId
        );

        Flow flow =
                flowValidator.validateAndGet(
                        publicId
                );

        tenantAccessService.validateFlowAccess(
                flow
        );

        FlowResponse flowResponse =
                flowMapper.toResponse(
                        flow
                );

        List<FlowNodeResponse> nodes =
                flowNodeService.getNodes(
                        publicId
                );

        List<FlowEdgeResponse> edges =
                flowEdgeService.getEdges(
                        publicId
                );

        log.debug(
                "Flow definition fetched successfully. " +
                        "publicId={}, nodeCount={}, edgeCount={}",
                publicId,
                nodes.size(),
                edges.size()
        );

        return FlowDefinitionResponse.builder()
                .flow(flowResponse)
                .nodes(nodes)
                .edges(edges)
                .build();
    }

    // =========================================================
    // GET NODES
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<FlowNodeResponse> getNodes(
            String flowPublicId) {

        log.debug(
                "Delegating Flow node retrieval. " +
                        "flowPublicId={}",
                flowPublicId
        );

        return flowNodeService.getNodes(
                flowPublicId
        );
    }

    // =========================================================
    // ADD NODE
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    public FlowNodeResponse addNode(
            AddFlowNodeRequest request) {

        log.info(
                "Delegating Flow node creation. " +
                        "flowPublicId={}, nodeKey={}, nodeType={}",
                request.getFlowPublicId(),
                request.getNodeKey(),
                request.getNodeType()
        );

        return flowNodeService.addNode(
                request
        );
    }

    // =========================================================
    // UPDATE NODE
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    public FlowNodeResponse updateNode(
            UpdateFlowNodeRequest request) {

        log.info(
                "Delegating Flow node update. " +
                        "nodePublicId={}",
                request.getPublicId()
        );

        return flowNodeService.updateNode(
                request
        );
    }

    // =========================================================
    // DELETE NODE
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteNode(
            String nodePublicId) {

        log.info(
                "Delegating Flow node deletion. " +
                        "nodePublicId={}",
                nodePublicId
        );

        flowNodeService.deleteNode(
                nodePublicId
        );
    }

    // =========================================================
    // ACTIVATE FLOW
    // =========================================================

    /**
     * {@inheritDoc}
     *
     * <p>
     * A Flow can only become ACTIVE after the complete graph
     * has passed structural validation.
     * </p>
     */
    @Override
    @Transactional
    public void activate(String publicId) {

        log.info("Publishing Flow. publicId={}", publicId);

        Flow targetFlow =
                flowValidator.validateAndGet(publicId);

        tenantAccessService.validateFlowAccess(targetFlow);

        // Validate the target before touching the current active flow.
        flowGraphValidator.validateForActivation(targetFlow);

        Long agentId = targetFlow.getAgent().getId();
        Long currentUserId = tenantAccessService.getCurrentUserId();

        // Do not allow a flow of an unrelated type to replace
        // the active inbound flow. Publish it only for its own type.
        if (targetFlow.getStatus() == FlowStatus.ARCHIVED) {
            throw new IllegalStateException(
                    "Archived Flow cannot be published."
            );
        }

        List<Flow> agentFlows =
                flowRepository.findAllByAgentIdAndIsDeleted(
                        agentId,
                        0
                );

        // Deactivate every other version for this Agent.
        /*
         * Deactivate only flows whose call-direction scope
         * overlaps with the flow being published.
         *
         * INBOUND publication:
         *   Deactivate INBOUND and BOTH.
         *   Preserve OUTBOUND.
         *
         * OUTBOUND publication:
         *   Deactivate OUTBOUND and BOTH.
         *   Preserve INBOUND.
         *
         * BOTH publication:
         *   Deactivate INBOUND, OUTBOUND and BOTH.
         */
        for (Flow existingFlow : agentFlows) {

            if (existingFlow.getId().equals(targetFlow.getId())) {
                continue;
            }

            if (existingFlow.getStatus() != FlowStatus.ACTIVE) {
                continue;
            }

            FlowType existingType = existingFlow.getFlowType();
            FlowType targetType = targetFlow.getFlowType();

            boolean overlappingDirection =
                    existingType == FlowType.BOTH
                            || targetType == FlowType.BOTH
                            || existingType == targetType;

            if (overlappingDirection) {

                existingFlow.setStatus(FlowStatus.INACTIVE);
                existingFlow.setIsActive(0);
                existingFlow.setUpdatedBy(currentUserId);

                flowRepository.save(existingFlow);

                log.info(
                        "Previous overlapping Flow deactivated. " +
                                "agentId={}, flowPublicId={}, flowType={}",
                        agentId,
                        existingFlow.getPublicId(),
                        existingType
                );
            }
        }

        // Activate the selected version.
        targetFlow.setStatus(FlowStatus.ACTIVE);
        targetFlow.setIsActive(1);
        targetFlow.setUpdatedBy(currentUserId);

        flowRepository.saveAndFlush(targetFlow);

        log.info(
                "Flow published successfully. agentId={}, " +
                        "flowPublicId={}, version={}",
                agentId,
                targetFlow.getPublicId(),
                targetFlow.getVersion()
        );
    }

    // =========================================================
    // DEACTIVATE FLOW
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    public void deactivate(
            String publicId) {

        log.info(
                "Deactivating Flow. publicId={}",
                publicId
        );

        Flow flow =
                flowValidator.validateAndGet(
                        publicId
                );

        tenantAccessService.validateFlowAccess(
                flow
        );

        flow.setStatus(
                FlowStatus.INACTIVE
        );

        flow.setIsActive(0);

        flow.setUpdatedBy(
                tenantAccessService.getCurrentUserId()
        );

        flowRepository.save(
                flow
        );

        log.info(
                "Flow deactivated successfully. publicId={}",
                publicId
        );
    }

    // =========================================================
    // DELETE FLOW
    // =========================================================

    /**
     * {@inheritDoc}
     */
    @Override
    public void delete(
            String publicId) {

        log.info(
                "Deleting Flow. publicId={}",
                publicId
        );

        Flow flow =
                flowValidator.validateAndGet(
                        publicId
                );

        tenantAccessService.validateFlowAccess(
                flow
        );

        flow.setIsDeleted(
                DELETED
        );

        flow.setUpdatedBy(
                tenantAccessService.getCurrentUserId()
        );

        flowRepository.save(
                flow
        );

        flowRepository.save(
                flow
        );

        log.info(
                "Flow deleted successfully. publicId={}",
                publicId
        );
    }

    @Override
    public List<FlowTypeResponse> getFlowTypes() {

        log.debug("Fetching supported flow types");

        return Arrays.stream(FlowType.values())
                .map(this::buildFlowTypeResponse)
                .toList();
    }

    /**
     * Builds the response representation for a flow type.
     *
     * @param flowType flow type
     * @return flow type response
     */
    private FlowTypeResponse buildFlowTypeResponse(FlowType flowType) {

        return FlowTypeResponse.builder()
                .code(flowType.name())
                .displayName(getFlowTypeDisplayName(flowType))
                .description(getFlowTypeDescription(flowType))
                .build();
    }

    /**
     * Returns the display name for the specified flow type.
     *
     * @param flowType flow type
     * @return display name
     */
    private String getFlowTypeDisplayName(FlowType flowType) {

        return switch (flowType) {
            case INBOUND -> "Inbound";
            case OUTBOUND -> "Outbound";
            case BOTH -> "Both";
        };
    }

    /**
     * Returns the description for the specified flow type.
     *
     * @param flowType flow type
     * @return description
     */
    private String getFlowTypeDescription(FlowType flowType) {

        return switch (flowType) {
            case INBOUND -> "Flow for incoming calls";
            case OUTBOUND -> "Flow for outgoing calls";
            case BOTH -> "Flow usable for inbound and outbound calls";
        };
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public FlowResponse getLatestByAgentPublicId(
            String agentPublicId) {

        log.debug(
                "Fetching latest Flow for Agent. agentPublicId={}",
                agentPublicId
        );

        Agent agent =
                agentValidator.validateAndGet(
                        agentPublicId
                );

        tenantAccessService.validateAgentAccess(
                agent
        );

        Flow flow =
                flowRepository
                        .findFirstByAgentIdAndIsDeletedOrderByVersionDesc(
                                agent.getId(),
                                0
                        )
                        .orElseThrow(() -> {

                            log.warn(
                                    "No Flow found for Agent. agentPublicId={}",
                                    agentPublicId
                            );

                            return new ResourceNotFoundException(
                                    FlowMessages.NOT_FOUND
                            );
                        });

        log.debug(
                "Latest Flow found. agentPublicId={}, flowPublicId={}",
                agentPublicId,
                flow.getPublicId()
        );

        return flowMapper.toResponse(
                flow
        );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public FlowDefinitionResponse saveWorkspace(
            String publicId,
            SaveFlowWorkspaceRequest request) {

        log.info(
                "Saving complete Flow workspace. flowPublicId={}",
                publicId
        );

        Flow flow =
                flowValidator.validateAndGet(
                        publicId
                );

        tenantAccessService.validateFlowAccess(
                flow
        );

        if (flow.getStatus() != FlowStatus.DRAFT) {
            throw new IllegalStateException(
                    "Published flows cannot be modified. " +
                            "Create or open a draft before saving changes."
            );
        }

        /*
         * ---------------------------------------------------------
         * 1. Update Flow metadata
         * ---------------------------------------------------------
         */
        UpdateFlowRequest flowUpdateRequest =
                UpdateFlowRequest.builder()
                        .publicId(
                                flow.getPublicId()
                        )
                        .agentPublicId(
                                flow.getAgent().getPublicId()
                        )
                        .name(
                                request.getName()
                        )
                        .description(
                                request.getDescription()
                        )
                        .flowType(
                                request.getFlowType()
                        )
                        .build();

        update(flowUpdateRequest);

        /*
         * ---------------------------------------------------------
         * 2. Read existing nodes
         * ---------------------------------------------------------
         */
        List<FlowNodeResponse> existingNodes =
                flowNodeService.getNodes(
                        publicId
                );

        /*
         * ---------------------------------------------------------
         * 3. Update existing nodes
         * ---------------------------------------------------------
         */
        for (SaveFlowNodeRequest nodeRequest :
                request.getNodes()) {

            if (nodeRequest.getPublicId() == null
                    || nodeRequest.getPublicId().isBlank()) {

                continue;
            }

            boolean existingNode =
                    existingNodes.stream()
                            .anyMatch(
                                    node ->
                                            node.getPublicId()
                                                    .equals(
                                                            nodeRequest
                                                                    .getPublicId()
                                                    )
                            );

            if (!existingNode) {

                log.warn(
                        "Flow node does not belong to Flow. " +
                                "flowPublicId={}, nodePublicId={}",
                        publicId,
                        nodeRequest.getPublicId()
                );

                throw new ResourceNotFoundException(
                        FlowMessages.NODE_NOT_FOUND
                );
            }

            UpdateFlowNodeRequest updateNodeRequest =
                    UpdateFlowNodeRequest.builder()
                            .publicId(
                                    nodeRequest.getPublicId()
                            )
                            .nodeKey(
                                    nodeRequest.getNodeKey()
                            )
                            .name(
                                    nodeRequest.getName()
                            )
                            .nodeType(
                                    nodeRequest.getNodeType()
                            )
                            .configuration(
                                    nodeRequest.getConfiguration()
                            )
                            .positionX(
                                    nodeRequest.getPositionX()
                            )
                            .positionY(
                                    nodeRequest.getPositionY()
                            )
                            .build();

            flowNodeService.updateNode(
                    updateNodeRequest
            );
        }

        /*
         * ---------------------------------------------------------
         * 4. Delete nodes removed from the canvas
         * ---------------------------------------------------------
         */
        for (FlowNodeResponse existingNode :
                existingNodes) {

            boolean stillExists =
                    request.getNodes()
                            .stream()
                            .anyMatch(
                                    node ->
                                            (
                                                    node.getPublicId() != null
                                                            && !node.getPublicId().isBlank()
                                                            && existingNode.getPublicId()
                                                            .equals(node.getPublicId())
                                            )
                                                    ||
                                                    (
                                                            (node.getPublicId() == null
                                                                    || node.getPublicId().isBlank())
                                                                    && existingNode.getNodeKey()
                                                                    .equals(node.getNodeKey())
                                                    )
                            );

            if (!stillExists) {

                /*
                 * Edges are removed before nodes so that
                 * deleted nodes cannot leave invalid connections.
                 */
                flowEdgeService
                        .getEdges(publicId)
                        .stream()
                        .filter(
                                edge ->
                                        existingNode
                                                .getNodeKey()
                                                .equals(
                                                        edge.getSourceNodeKey()
                                                )
                                                || existingNode
                                                .getNodeKey()
                                                .equals(
                                                        edge.getTargetNodeKey()
                                                )
                        )
                        .forEach(
                                edge ->
                                        flowEdgeService.deleteEdge(
                                                edge.getPublicId()
                                        )
                        );

                flowNodeService.deleteNode(
                        existingNode.getPublicId()
                );
            }
        }

        /*
         * ---------------------------------------------------------
         * 5. Create new nodes
         * ---------------------------------------------------------
         */
        for (SaveFlowNodeRequest nodeRequest :
                request.getNodes()) {

            if (nodeRequest.getPublicId() != null
                    && !nodeRequest.getPublicId().isBlank()) {

                continue;
            }

            AddFlowNodeRequest addNodeRequest =
                    AddFlowNodeRequest.builder()
                            .flowPublicId(
                                    publicId
                            )
                            .nodeKey(
                                    nodeRequest.getNodeKey()
                            )
                            .name(
                                    nodeRequest.getName()
                            )
                            .nodeType(
                                    nodeRequest.getNodeType()
                            )
                            .configuration(
                                    nodeRequest.getConfiguration()
                            )
                            .positionX(
                                    nodeRequest.getPositionX()
                            )
                            .positionY(
                                    nodeRequest.getPositionY()
                            )
                            .build();

            flowNodeService.saveWorkspaceNode(
                    addNodeRequest
            );
        }

        /*
         * ---------------------------------------------------------
         * 6. Replace existing edges with submitted edges
         * ---------------------------------------------------------
         *
         * Edge update is not currently exposed by FlowEdgeService.
         * Therefore the safest implementation is:
         *
         * delete current active edges
         * create edges exactly as submitted by the Builder
         */
        List<FlowEdgeResponse> existingEdges =
                flowEdgeService.getEdges(
                        publicId
                );

        for (FlowEdgeResponse edge :
                existingEdges) {

            flowEdgeService.deleteEdge(
                    edge.getPublicId()
            );
        }

        /*
         * ---------------------------------------------------------
         * 7. Create submitted edges
         * ---------------------------------------------------------
         */

        if (request.getEdges() != null) {

            // Track connections already processed in this workspace request.
            Set<String> processedEdges = new HashSet<>();

            for (SaveFlowEdgeRequest edgeRequest :
                    request.getEdges()) {

                String sourcePort =
                        (edgeRequest.getSourcePort() == null ||
                                edgeRequest.getSourcePort().isBlank())
                                ? "main"
                                : edgeRequest.getSourcePort();

                String targetPort =
                        (edgeRequest.getTargetPort() == null ||
                                edgeRequest.getTargetPort().isBlank())
                                ? "main"
                                : edgeRequest.getTargetPort();

                // Create a unique key for this connection.
                String edgeKey = String.join("::",
                        edgeRequest.getSourceNodeKey(),
                        sourcePort,
                        edgeRequest.getTargetNodeKey(),
                        targetPort
                );

                // Skip the connection if it was already submitted.
                if (!processedEdges.add(edgeKey)) {
                    log.warn(
                            "Skipping duplicate workspace edge: {}",
                            edgeKey
                    );
                    continue;
                }

                AddFlowEdgeRequest addEdgeRequest =
                        AddFlowEdgeRequest.builder()
                                .flowPublicId(publicId)
                                .sourceNodeKey(
                                        edgeRequest.getSourceNodeKey()
                                )
                                .sourcePort(sourcePort)
                                .targetNodeKey(
                                        edgeRequest.getTargetNodeKey()
                                )
                                .targetPort(targetPort)
                                .label(edgeRequest.getLabel())
                                .conditionExpression(
                                        edgeRequest.getConditionExpression()
                                )
                                .priority(edgeRequest.getPriority())
                                .build();

                flowEdgeService.addEdge(addEdgeRequest);
            }
        }


        /*
         * ---------------------------------------------------------
         * 8. Draft workspace validation
         * ---------------------------------------------------------
         *
         * A draft may contain:
         * - Incomplete node configurations
         * - Unconnected Switch outputs
         * - Partially connected branches
         * - Missing START or END nodes
         *
         * Only validate that the Flow exists and the
         * authenticated user has access to it.
         *
         * Full graph validation is performed during activation.
         */

        flowValidator.validateAndGet(publicId);

        log.info(
                "Draft workspace saved successfully. " +
                        "flowPublicId={}, nodeCount={}, edgeCount={}",
                publicId,
                flowNodeService.getNodes(publicId).size(),
                flowEdgeService.getEdges(publicId).size()
        );

        log.info(
                "Flow workspace saved successfully. " +
                        "flowPublicId={}, nodeCount={}, edgeCount={}",
                publicId,
                flowNodeService.getNodes(publicId).size(),
                flowEdgeService.getEdges(publicId).size()
        );

        return getDefinition(
                publicId
        );
    }


    /**
     * Retrieves an existing working draft for an Agent.
     *
     * If no draft exists, this method currently reports that
     * a draft must be created before it can be loaded.
     *
     * @param agentPublicId Agent public identifier
     * @return complete draft definition
     */
    @Override
    @Transactional
    public FlowDefinitionResponse getOrCreateDraftForAgent(
            String agentPublicId) {

        log.info(
                "Getting or creating working draft. agentPublicId={}",
                agentPublicId
        );

        Agent agent = agentValidator.validateAndGet(agentPublicId);

        tenantAccessService.validateAgentAccess(agent);

        // 1. Return an existing draft if available.
        Flow draft = flowRepository
                .findFirstByAgentIdAndStatusAndIsDeletedOrderByVersionDesc(
                        agent.getId(),
                        FlowStatus.DRAFT,
                        0
                )
                .orElse(null);

        if (draft != null) {
            log.info(
                    "Existing draft found. agentPublicId={}, flowPublicId={}",
                    agentPublicId,
                    draft.getPublicId()
            );

            return getDefinition(draft.getPublicId());
        }

        // 2. Find the latest existing non-draft flow.
        Flow sourceFlow = flowRepository
                .findFirstByAgentIdAndStatusAndIsDeletedOrderByVersionDesc(
                        agent.getId(),
                        FlowStatus.ACTIVE,
                        0
                )
                .orElse(null);

        // If no ACTIVE flow exists, fall back to the latest flow
        // belonging to this Agent.
        if (sourceFlow == null) {
            sourceFlow = flowRepository
                    .findFirstByAgentIdAndIsDeletedOrderByVersionDesc(
                            agent.getId(),
                            0
                    )
                    .orElse(null);
        }

        // 3. No existing flow: there is nothing to clone.
        if (sourceFlow == null) {
            throw new ResourceNotFoundException(
                    "No existing Flow found for this Agent."
            );
        }

        // Do not clone a draft into another draft.
        if (sourceFlow.getStatus() == FlowStatus.DRAFT) {
            throw new ResourceNotFoundException(
                    "No published Flow exists for this Agent."
            );
        }

        // 4. Create a new independent DRAFT.
        Flow newDraft = new Flow();

        newDraft.setAgent(agent);
        newDraft.setName(sourceFlow.getName());
        newDraft.setDescription(sourceFlow.getDescription());
        newDraft.setFlowType(sourceFlow.getFlowType());
        newDraft.setStatus(FlowStatus.DRAFT);
        newDraft.setIsActive(0);
        newDraft.setVersion(
                sourceFlow.getVersion() == null
                        ? 1
                        : sourceFlow.getVersion() + 1
        );
        newDraft.setCreatedBy(
                tenantAccessService.getCurrentUserId()
        );

        newDraft = flowRepository.save(newDraft);

        // 5. Clone all active nodes and maintain old-key -> new-node mapping.
        List<FlowNode> sourceNodes =
                flowNodeRepository.findByFlowIdAndIsDeletedOrderByIdAsc(
                        sourceFlow.getId(),
                        0
                );

        Map<String, FlowNode> clonedNodes = new HashMap<>();

        Long currentUserId = tenantAccessService.getCurrentUserId();

        for (FlowNode sourceNode : sourceNodes) {

            FlowNode clonedNode = new FlowNode();

            clonedNode.setFlow(newDraft);
            clonedNode.setNodeKey(sourceNode.getNodeKey());
            clonedNode.setName(sourceNode.getName());
            clonedNode.setNodeType(sourceNode.getNodeType());
            clonedNode.setConfiguration(sourceNode.getConfiguration());
            clonedNode.setPositionX(sourceNode.getPositionX());
            clonedNode.setPositionY(sourceNode.getPositionY());
            clonedNode.setCreatedBy(currentUserId);

            clonedNode = flowNodeRepository.save(clonedNode);

            clonedNodes.put(
                    sourceNode.getNodeKey(),
                    clonedNode
            );
        }

        // 6. Clone edges using the newly created node references.
        List<FlowEdge> sourceEdges =
                flowEdgeRepository.findByFlowIdAndIsDeleted(
                        sourceFlow.getId(),
                        0
                );

        for (FlowEdge sourceEdge : sourceEdges) {

            FlowNode clonedSource =
                    clonedNodes.get(
                            sourceEdge.getSourceNode().getNodeKey()
                    );

            FlowNode clonedTarget =
                    clonedNodes.get(
                            sourceEdge.getTargetNode().getNodeKey()
                    );

            if (clonedSource == null || clonedTarget == null) {
                log.warn(
                        "Skipping edge because a cloned node was not found. edgePublicId={}",
                        sourceEdge.getPublicId()
                );
                continue;
            }

            FlowEdge clonedEdge = new FlowEdge();

            clonedEdge.setFlow(newDraft);
            clonedEdge.setSourceNode(clonedSource);
            clonedEdge.setSourcePort(sourceEdge.getSourcePort());
            clonedEdge.setTargetNode(clonedTarget);
            clonedEdge.setTargetPort(sourceEdge.getTargetPort());
            clonedEdge.setLabel(sourceEdge.getLabel());
            clonedEdge.setConditionExpression(
                    sourceEdge.getConditionExpression()
            );
            clonedEdge.setPriority(sourceEdge.getPriority());
            clonedEdge.setCreatedBy(currentUserId);

            flowEdgeRepository.save(clonedEdge);
        }

        log.info(
                "Draft created by cloning existing Flow. agentPublicId={}, sourceFlowPublicId={}, draftPublicId={}, nodeCount={}, edgeCount={}",
                agentPublicId,
                sourceFlow.getPublicId(),
                newDraft.getPublicId(),
                clonedNodes.size(),
                sourceEdges.size()
        );

        // 7. Return the complete cloned definition.
        return getDefinition(newDraft.getPublicId());
    }

    private boolean shouldDeactivate(
            FlowType existingType,
            FlowType publishingType) {

        if (publishingType == FlowType.BOTH) {
            return true;
        }

        if (publishingType == FlowType.INBOUND) {
            return existingType == FlowType.INBOUND
                    || existingType == FlowType.BOTH;
        }

        if (publishingType == FlowType.OUTBOUND) {
            return existingType == FlowType.OUTBOUND
                    || existingType == FlowType.BOTH;
        }

        return false;
    }
}