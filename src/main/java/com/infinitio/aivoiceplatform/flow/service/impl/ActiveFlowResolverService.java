
package com.infinitio.aivoiceplatform.flow.service.impl;

import com.infinitio.aivoiceplatform.flow.constant.FlowStatus;
import com.infinitio.aivoiceplatform.flow.constant.FlowType;
import com.infinitio.aivoiceplatform.flow.entity.Flow;
import com.infinitio.aivoiceplatform.flow.repository.FlowRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ActiveFlowResolverService {

    private final FlowRepository flowRepository;

    /**
     * Resolves the currently published flow for an Agent
     * and a particular call direction.
     *
     * INBOUND  -> INBOUND or BOTH
     * OUTBOUND -> OUTBOUND or BOTH
     */
    public Flow resolveActiveFlow(
            Long agentId,
            FlowType requestedType) {

        if (agentId == null) {
            throw new IllegalStateException(
                    "Agent is required to resolve an active Flow."
            );
        }

        if (requestedType == null
                || requestedType == FlowType.BOTH) {
            throw new IllegalArgumentException(
                    "A specific call direction is required."
            );
        }

        List<Flow> activeFlows =
                flowRepository.findAllByAgentIdAndIsDeleted(
                        agentId,
                        0
                );

        List<Flow> compatibleFlows = activeFlows.stream()
                .filter(Objects::nonNull)
                .filter(flow ->
                        Objects.equals(flow.getIsDeleted(), 0))
                .filter(flow ->
                        Objects.equals(flow.getIsActive(), 1))
                .filter(flow ->
                        flow.getStatus() == FlowStatus.ACTIVE)
                .filter(flow ->
                        flow.getFlowType() == requestedType
                                || flow.getFlowType() == FlowType.BOTH)
                .toList();

        if (compatibleFlows.isEmpty()) {

            log.error(
                    "No active compatible Flow found. " +
                            "agentId={}, requestedType={}",
                    agentId,
                    requestedType
            );

            throw new IllegalStateException(
                    "No active published "
                            + requestedType
                            + " Flow is configured for this Agent. "
                            + "Please publish an appropriate Flow."
            );
        }

        if (compatibleFlows.size() > 1) {

            log.error(
                    "Multiple active compatible Flows found. " +
                            "agentId={}, requestedType={}, count={}",
                    agentId,
                    requestedType,
                    compatibleFlows.size()
            );

            throw new IllegalStateException(
                    "Multiple active "
                            + requestedType
                            + " compatible Flows found for this Agent. "
                            + "Please correct the Flow configuration."
            );
        }

        Flow selectedFlow = compatibleFlows.get(0);

        log.info(
                "Active Flow resolved. agentId={}, " +
                        "requestedType={}, flowPublicId={}, " +
                        "flowType={}, version={}",
                agentId,
                requestedType,
                selectedFlow.getPublicId(),
                selectedFlow.getFlowType(),
                selectedFlow.getVersion()
        );

        return selectedFlow;
    }
}
