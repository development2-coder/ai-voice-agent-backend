
package com.infinitio.aivoiceplatform.telephony.service.impl;

import com.infinitio.aivoiceplatform.telephony.entity.WarmTransferSession;
import com.infinitio.aivoiceplatform.telephony.repository.WarmTransferSessionRepository;
import com.infinitio.aivoiceplatform.telephony.service.WarmTransferSessionService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class WarmTransferSessionServiceImpl
        implements WarmTransferSessionService {

    private final WarmTransferSessionRepository repository;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WarmTransferSession create(String providerCallId, Long createdBy) {

        validateRequired(providerCallId, "Provider call ID");

        WarmTransferSession session =
                repository.findByProviderCallId(providerCallId)
                        .orElseGet(() -> {
                            WarmTransferSession newSession =
                                    new WarmTransferSession();

                            newSession.setProviderCallId(providerCallId);
                            newSession.setTransferStatus("INITIATED");
                            newSession.setAnnouncementStatus("PENDING");
                            newSession.setCreatedBy(createdBy);

                            return newSession;
                        });

        WarmTransferSession saved = repository.saveAndFlush(session);

        log.info(
                "Warm transfer session saved. id={}, providerCallId={}, status={}",
                saved.getId(),
                saved.getProviderCallId(),
                saved.getTransferStatus()
        );

        return saved;
    }

    @Override
    @Transactional(readOnly = true)
    public WarmTransferSession getRequired(String providerCallId) {

        validateRequired(providerCallId, "Provider call ID");

        Optional<WarmTransferSession> session =
                repository.findByProviderCallId(providerCallId);

        log.info(
                "Looking up warm transfer session. providerCallId={}, found={}",
                providerCallId,
                session.isPresent()
        );

        return session.orElseThrow(() -> new IllegalStateException(
                "Warm transfer session not found: " + providerCallId
        ));

//        return repository.findByProviderCallId(providerCallId)
//                .orElseThrow(() -> new IllegalStateException(
//                        "Warm transfer session not found: " + providerCallId
//                ));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WarmTransferSession updateBridge(
            String providerCallId,
            String bridgeSid) {

        validateRequired(bridgeSid, "Bridge SID");

        WarmTransferSession session = getRequired(providerCallId);

        validateSameOrUnset(
                session.getBridgeSid(), bridgeSid, "Bridge SID"
        );

        session.setBridgeSid(bridgeSid);

        return repository.save(session);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WarmTransferSession updateSupervisorLeg(
            String providerCallId,
            String supervisorLegSid) {

        validateRequired(supervisorLegSid, "Supervisor leg SID");

        WarmTransferSession session = getRequired(providerCallId);

        validateSameOrUnset(
                session.getSupervisorLegSid(),
                supervisorLegSid,
                "Supervisor leg SID"
        );

        session.setSupervisorLegSid(supervisorLegSid);

        return repository.save(session);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WarmTransferSession updateCustomerLeg(
            String providerCallId,
            String customerLegSid) {

        validateRequired(customerLegSid, "Customer leg SID");

        WarmTransferSession session = getRequired(providerCallId);

        validateSameOrUnset(
                session.getCustomerLegSid(),
                customerLegSid,
                "Customer leg SID"
        );

        session.setCustomerLegSid(customerLegSid);

        return repository.save(session);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WarmTransferSession updateAiLeg(
            String providerCallId,
            String aiLegSid) {

        validateRequired(aiLegSid, "AI leg SID");

        WarmTransferSession session = getRequired(providerCallId);

        validateSameOrUnset(
                session.getAiLegSid(), aiLegSid, "AI leg SID"
        );

        session.setAiLegSid(aiLegSid);

        return repository.save(session);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WarmTransferSession updateStatus(
            String providerCallId,
            String status) {

        validateRequired(status, "Transfer status");

        WarmTransferSession session = getRequired(providerCallId);

        session.setTransferStatus(status);

        return repository.save(session);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WarmTransferSession updateAnnouncementStatus(
            String providerCallId,
            String status) {

        validateRequired(status, "Announcement status");

        WarmTransferSession session = getRequired(providerCallId);

        session.setAnnouncementStatus(status);

        return repository.save(session);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WarmTransferSession updateFailure(
            String providerCallId,
            String reason) {

        WarmTransferSession session = getRequired(providerCallId);

        session.setTransferStatus("FAILED");
        session.setFailureReason(
                reason == null ? "Unknown warm transfer failure" : reason
        );

        log.error(
                "Warm transfer failed. providerCallId={}, reason={}",
                providerCallId,
                reason
        );

        return repository.save(session);
    }

    private void validateRequired(String value, String fieldName) {

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    fieldName + " is required."
            );
        }
    }

    private void validateSameOrUnset(
            String existing,
            String incoming,
            String fieldName) {

        if (existing != null
                && !existing.equals(incoming)) {

            throw new IllegalStateException(
                    fieldName + " is already assigned to this transfer."
            );
        }
    }
}
