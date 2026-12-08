package com.infinitio.aivoiceplatform.telephony.controller;

import com.infinitio.aivoiceplatform.telephony.dto.response.ExotelTransferResponseDto;
import com.infinitio.aivoiceplatform.telephony.service.ExotelTransferService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.infinitio.aivoiceplatform.telephony.config.ExotelProperties;
import com.infinitio.aivoiceplatform.telephony.dto.response.SupervisorTransferAnnouncementDto;

import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
/**
 * Provides application-side transfer routing APIs for Exotel.
 *
 * <p>
 * Exotel uses this endpoint during the transfer handoff to
 * retrieve the destination selected by the application Flow.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/telephony/exotel")
@RequiredArgsConstructor
public class ExotelTransferController {

    private final ExotelTransferService exotelTransferService;

    private final ExotelProperties exotelProperties;

    /**
     * Retrieves the destination configured for an active
     * Exotel transfer.
     *
     * @param callSid Exotel CallSid
     * @return transfer destination
     */
    @GetMapping("/transfer")
    public ResponseEntity<ExotelTransferResponseDto>
    getTransferDestination(
            @RequestParam("CallSid")
            String callSid) {

        log.info(
                "Exotel transfer destination requested. "
                        + "callSid={}",
                callSid
        );

        ExotelTransferResponseDto response =
                exotelTransferService
                        .getTransferDestination(callSid);

        return ResponseEntity.ok(response);
    }


    @GetMapping("/transfer-check")
    public ResponseEntity<Void> checkTransferRequested(
            @RequestParam("CallSid") String callSid) {

        log.info(
                "Exotel transfer check requested. CallSid={}",
                callSid
        );

        boolean transferRequested =
                exotelTransferService.isTransferRequested(callSid);

        if (transferRequested) {

            log.info(
                    "Transfer approved for Exotel call. CallSid={}",
                    callSid
            );

            return ResponseEntity.ok().build();
        }

        log.info(
                "No transfer requested for Exotel call. CallSid={}",
                callSid
        );

        return ResponseEntity
                .status(HttpStatus.FOUND)
                .build();
    }


    @GetMapping("/transfer-announcement")
    public ResponseEntity<SupervisorTransferAnnouncementDto>
    getSupervisorAnnouncement(
            @RequestParam("CallSid") String callSid,
            @RequestParam("token") String token) {

        String configuredSecret =
                exotelProperties.getTransferWebhookSecret();

        // Fail closed if the secret is not configured.
        if (configuredSecret == null || configuredSecret.isBlank()) {
            log.error(
                    "Exotel transfer webhook secret is not configured."
            );

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Transfer announcement authentication is not configured."
            );
        }

        if (token == null || token.isBlank()
                || !MessageDigest.isEqual(
                configuredSecret.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8))) {

            log.warn(
                    "Unauthorized supervisor announcement request."
            );

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid transfer authentication."
            );
        }

        log.info(
                "Supervisor announcement requested. CallSid={}",
                callSid
        );

        SupervisorTransferAnnouncementDto response =
                exotelTransferService.getSupervisorAnnouncement(callSid);

        return ResponseEntity.ok(response);
    }


}