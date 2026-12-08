package com.infinitio.aivoiceplatform.voicequality.controller;

import com.infinitio.aivoiceplatform.auth.service.CurrentUserService;
import com.infinitio.aivoiceplatform.common.dto.ApiResponse;
import com.infinitio.aivoiceplatform.common.util.ResponseBuilder;

import com.infinitio.aivoiceplatform.master.role.constant.RoleConstants;

import com.infinitio.aivoiceplatform.user.entity.User;

import com.infinitio.aivoiceplatform.voicequality.dto.response.*;

import com.infinitio.aivoiceplatform.voicequality.service.VoiceQualityService;

import com.infinitio.aivoiceplatform.exception.ForbiddenException;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/voice-quality")
@Tag(
        name = "AI Voice Quality",
        description = "AI voice quality analytics APIs"
)
public class VoiceQualityController {

    private final VoiceQualityService voiceQualityService;

    private final CurrentUserService currentUserService;

    @GetMapping("/overview")
    @Operation(summary = "Get AI voice quality overview")
    public ResponseEntity<ApiResponse<VoiceQualityOverviewResponse>>
    getOverview(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to) {

        User user = currentUserService.getCurrentUser();

        validateDates(from, to);

        String tenantId = getTenantId(user);

        return ResponseBuilder.success(
                voiceQualityService.getOverview(
                        tenantId,
                        from,
                        to
                ),
                "Voice quality overview fetched successfully."
        );
    }

    @GetMapping("/trends")
    @Operation(summary = "Get AI voice quality trends")
    public ResponseEntity<ApiResponse<List<VoiceQualityTrendResponse>>>
    getTrends(
            @RequestParam(defaultValue = "7") int days) {

        User user = currentUserService.getCurrentUser();

        String tenantId = getTenantId(user);

        return ResponseBuilder.success(
                voiceQualityService.getTrends(
                        tenantId,
                        days
                ),
                "Voice quality trends fetched successfully."
        );
    }

    @GetMapping("/providers")
    @Operation(summary = "Get provider quality comparison")
    public ResponseEntity<ApiResponse<ProviderQualityResponse>>
    getProviders(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to) {

        User user = currentUserService.getCurrentUser();

        validateDates(from, to);

        String tenantId = getTenantId(user);

        return ResponseBuilder.success(
                voiceQualityService.getProviderQuality(
                        tenantId,
                        from,
                        to
                ),
                "Provider quality fetched successfully."
        );
    }


    private String getTenantId(User user) {

        boolean superAdmin =
                user.getRole() != null
                        && RoleConstants.SUPER_ADMIN.equalsIgnoreCase(
                        user.getRole().getRoleCode()
                );

        if (superAdmin) {
            return null;
        }

        if (user.getTenant() == null
                || user.getTenant().getPublicId() == null) {

            throw new ForbiddenException(
                    "Tenant information is unavailable for this user."
            );
        }

        return user.getTenant().getPublicId();
    }


    private void validateDates(
            LocalDate from,
            LocalDate to) {

        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException(
                    "'from' date cannot be after 'to' date."
            );
        }

        if (to != null && to.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException(
                    "'to' date cannot be in the future."
            );
        }
    }
}