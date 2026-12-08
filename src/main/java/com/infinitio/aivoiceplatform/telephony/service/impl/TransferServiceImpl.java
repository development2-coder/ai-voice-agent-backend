package com.infinitio.aivoiceplatform.telephony.service.impl;

import com.infinitio.aivoiceplatform.call.entity.Call;
import com.infinitio.aivoiceplatform.call.repository.CallRepository;
import com.infinitio.aivoiceplatform.common.constants.ApplicationConstants;
import com.infinitio.aivoiceplatform.telephony.dto.response.TransferPlanResponseDto;
import com.infinitio.aivoiceplatform.telephony.service.TransferService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provider-independent implementation of transfer-plan retrieval.
 *
 * <p>
 * This service reads the transfer decision already saved by the
 * Flow Builder runtime. It does not invoke provider-specific APIs.
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferServiceImpl implements TransferService {

    private final CallRepository callRepository;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public TransferPlanResponseDto getTransferPlan(String callPublicId) {

        if (callPublicId == null || callPublicId.isBlank()) {
            throw new IllegalArgumentException(
                    "Application call public ID is required."
            );
        }

        Call call = callRepository
                .findByPublicIdAndIsDeleted(
                        callPublicId,
                        ApplicationConstants.NOT_DELETED
                )
                .orElseThrow(() -> new IllegalStateException(
                        "Call not found: " + callPublicId
                ));

        if (!Boolean.TRUE.equals(call.getTransferRequested())) {
            throw new IllegalStateException(
                    "Transfer has not been requested for this call."
            );
        }

        String transferMode = normalizeTransferMode(
                call.getTransferMode()
        );

        String fallbackStrategy = normalizeFallbackStrategy(
                call.getTransferFallbackStrategy()
        );

        String destination = blankToNull(
                call.getTransferDestination()
        );

        boolean warmHangupFallback =
                "WARM".equals(transferMode)
                        && "HANGUP".equals(fallbackStrategy);

        if ((destination == null || destination.isBlank())
                && !warmHangupFallback) {

            throw new IllegalStateException(
                    "Transfer destination is not configured."
            );
        }

        String fallbackDestination = blankToNull(
                call.getTransferFallbackDestination()
        );

        String fallbackMessage = blankToNull(
                call.getTransferFallbackMessage()
        );

        if ("DEPARTMENT".equals(fallbackStrategy)
                && fallbackDestination == null) {
            throw new IllegalStateException(
                    "Department fallback is selected but no fallback "
                            + "destination is configured."
            );
        }

        log.info(
                "Transfer plan resolved. callPublicId={}, mode={}, "
                        + "fallbackStrategy={}",
                callPublicId,
                transferMode,
                fallbackStrategy
        );

        return TransferPlanResponseDto.builder()
                .callPublicId(call.getPublicId())
                .transferMode(transferMode)
                .primaryDestination(destination)
                .fallbackStrategy(fallbackStrategy)
                .fallbackDestination(fallbackDestination)
                .fallbackMessage(fallbackMessage)
                .build();
    }

    private String normalizeTransferMode(String value) {

        String mode = value == null || value.isBlank()
                ? "DIRECT"
                : value.trim().toUpperCase();

        if (!"DIRECT".equals(mode) && !"WARM".equals(mode)) {
            throw new IllegalStateException(
                    "Unsupported transfer mode: " + mode
            );
        }

        return mode;
    }

    private String normalizeFallbackStrategy(String value) {

        String strategy = value == null || value.isBlank()
                ? "AI"
                : value.trim().toUpperCase(java.util.Locale.ROOT);

        if (!"AI".equals(strategy)
                && !"DEPARTMENT".equals(strategy)
                && !"HANGUP".equals(strategy)) {

            throw new IllegalStateException(
                    "Unsupported transfer fallback strategy: " + strategy
            );
        }

        return strategy;
    }

    private String requireValue(String value, String message) {

        if (value == null || value.isBlank()) {
            throw new IllegalStateException(message);
        }

        return value.trim();
    }

    private String blankToNull(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }
}