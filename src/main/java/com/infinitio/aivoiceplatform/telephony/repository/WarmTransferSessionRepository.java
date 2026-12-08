
package com.infinitio.aivoiceplatform.telephony.repository;

import com.infinitio.aivoiceplatform.telephony.entity.WarmTransferSession;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WarmTransferSessionRepository
        extends JpaRepository<WarmTransferSession, Long> {

    Optional<WarmTransferSession> findByProviderCallId(
            String providerCallId
    );

    boolean existsByProviderCallId(String providerCallId);

    Optional<WarmTransferSession> findBySupervisorLegSid(
            String supervisorLegSid
    );
}
