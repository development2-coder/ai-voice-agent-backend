package com.infinitio.aivoiceplatform.telephony.controller;

import com.fasterxml.jackson.databind.JsonNode;

import com.infinitio.aivoiceplatform.telephony.entity.WarmTransferSession;
import com.infinitio.aivoiceplatform.telephony.repository.WarmTransferSessionRepository;
import com.infinitio.aivoiceplatform.telephony.service.ExotelBridgeService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/telephony/exotel/bridge")
public class ExotelBridgeEventController {

    private final ExotelBridgeService exotelBridgeService;

    private final WarmTransferSessionRepository sessionRepository;

    @PostMapping("/events")
    public ResponseEntity<Void> handleEvent(
            @RequestBody JsonNode event) {

        String eventName = firstText(
                event.path("event_name"),
                event.path("event")
        );

        JsonNode data = event.path("data");

        String legSid = firstText(
                data.path("leg_sid"),
                data.path("sid")
        );

        String providerCallId = firstText(
                data.path("custom_param"),
                data.path("session_id"),
                event.path("action_custom_parameter")
        );

        // Prefer resolving the session from the actual supervisor leg SID.
        Optional<WarmTransferSession> sessionOptional =
                Optional.empty();

        if (legSid != null && !legSid.isBlank()) {
            sessionOptional =
                    sessionRepository.findBySupervisorLegSid(legSid);
        }

        if (sessionOptional.isPresent()) {
            providerCallId =
                    sessionOptional.get().getProviderCallId();
        } else if (providerCallId != null && !providerCallId.isBlank()) {
            sessionOptional =
                    sessionRepository.findByProviderCallId(providerCallId);
        }

// Do not process an event for an unknown session.
        if (sessionOptional.isEmpty()) {
            log.warn(
                    "No warm transfer session found for Exotel callback. providerCallId={}, legSid={}, payload={}",
                    providerCallId,
                    legSid,
                    event
            );
            return ResponseEntity.ok().build();
        }

// Verify that the callback belongs to the saved supervisor leg.
        WarmTransferSession transferSession = sessionOptional.get();

        if (legSid != null
                && transferSession.getSupervisorLegSid() != null
                && !legSid.equals(transferSession.getSupervisorLegSid())) {
            log.warn(
                    "Ignoring callback from a non-supervisor leg. providerCallId={}, callbackLegSid={}",
                    providerCallId,
                    legSid
            );
            return ResponseEntity.ok().build();
        }

        providerCallId = transferSession.getProviderCallId();

        if (eventName == null || providerCallId == null) {

            log.warn(
                    "Ignoring Exotel event: unable to identify warm transfer. " +
                            "eventName={}, legSid={}, payload={}",
                    eventName,
                    legSid,
                    event
            );

            return ResponseEntity.ok().build();
        }

        try {

            switch (eventName.toLowerCase()) {

                case "leg_answered" -> {

                    if (sessionOptional.isEmpty()) {
                        log.warn(
                                "Ignoring leg_answered event because the " +
                                        "leg is not a saved supervisor leg. " +
                                        "legSid={}",
                                legSid
                        );
                        break;
                    }

                    exotelBridgeService.handleSupervisorAnswered(
                            providerCallId,
                            legSid
                    );
                }

                case "say_completed", "play_completed" -> {

                    if (sessionOptional.isEmpty()) {
                        log.warn(
                                "Ignoring playback completion for a leg " +
                                        "that is not the supervisor leg. " +
                                        "legSid={}",
                                legSid
                        );
                        break;
                    }

                    exotelBridgeService
                            .handleSupervisorAnnouncementCompleted(
                                    providerCallId
                            );
                }

                case "leg_failed_to_create", "dial_failed" -> {

                    if (sessionOptional.isPresent()) {
                        exotelBridgeService.handleSupervisorRejected(
                                providerCallId
                        );
                    }
                }

                case "leg_terminated" -> {

                    if (sessionOptional.isEmpty()) {
                        break;
                    }

                    WarmTransferSession session =
                            sessionOptional.get();

                    // A supervisor leg ending after bridge establishment
                    // is not a failed initial transfer.
                    if ("WAITING_FOR_SUPERVISOR".equalsIgnoreCase(
                            session.getTransferStatus())) {

                        exotelBridgeService.handleSupervisorRejected(
                                providerCallId
                        );
                    }
                }

                default -> log.info(
                        "Unhandled Exotel bridge event. eventName={}, " +
                                "providerCallId={}, legSid={}",
                        eventName,
                        providerCallId,
                        legSid
                );
            }

        } catch (Exception exception) {

            log.error(
                    "Error processing Exotel bridge event. " +
                            "eventName={}, providerCallId={}, legSid={}",
                    eventName,
                    providerCallId,
                    legSid,
                    exception
            );
        }

        return ResponseEntity.ok().build();
    }

    private String firstText(JsonNode... nodes) {

        for (JsonNode node : nodes) {

            if (node != null
                    && !node.isMissingNode()
                    && !node.isNull()) {

                String value = node.asText();

                if (value != null && !value.isBlank()) {
                    return value;
                }
            }
        }

        return null;
    }
}