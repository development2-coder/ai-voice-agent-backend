
package com.infinitio.aivoiceplatform.telephony.controller;

import com.infinitio.aivoiceplatform.telephony.dto.response.TransferPlanResponseDto;
import com.infinitio.aivoiceplatform.telephony.service.TransferService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provider-independent transfer-plan API.
 *
 * <p>
 * This controller exposes the platform's transfer policy.
 * Provider-specific adapters remain responsible for translating
 * provider callbacks and executing supported transfer operations.
 * </p>
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/calls")
@RequiredArgsConstructor
public class TransferController {

    private final TransferService transferService;

    /**
     * Retrieves the transfer plan for an application call.
     *
     * @param callPublicId public ID of the application call
     * @return configured transfer plan
     */
    @GetMapping("/{callPublicId}/transfer-plan")
    public ResponseEntity<TransferPlanResponseDto> getTransferPlan(
            @PathVariable String callPublicId) {

        log.info(
                "Transfer plan requested. callPublicId={}",
                callPublicId
        );

        TransferPlanResponseDto response =
                transferService.getTransferPlan(callPublicId);

        return ResponseEntity.ok(response);
    }
}
