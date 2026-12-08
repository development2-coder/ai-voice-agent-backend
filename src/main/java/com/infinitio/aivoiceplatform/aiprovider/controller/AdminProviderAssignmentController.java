package com.infinitio.aivoiceplatform.aiprovider.controller;

import com.infinitio.aivoiceplatform.aiprovider.dto.request.AssignAdminProvidersRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AdminProviderAssignmentListResponse;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AdminProviderOverviewResponse;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AiProviderModelResponse;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AssignableAdminResponse;
import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import com.infinitio.aivoiceplatform.aiprovider.service.AdminProviderAssignmentService;
import com.infinitio.aivoiceplatform.common.dto.ApiResponse;
import com.infinitio.aivoiceplatform.common.util.ResponseBuilder;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/ai-providers")
@Tag(
        name = "Admin Provider Assignments",
        description = "Assign and retrieve AI providers for Admin users"
)
public class AdminProviderAssignmentController {

    private final AdminProviderAssignmentService assignmentService;


    // =========================================================
    // ASSIGN PROVIDERS - SUPER ADMIN
    // =========================================================

    @Operation(
            summary = "Assign multiple providers to an Admin"
    )
    @PutMapping("/admin-assignments")
    public ResponseEntity<ApiResponse<AdminProviderAssignmentListResponse>>
    assignProviders(
            @Valid @RequestBody
            AssignAdminProvidersRequest request) {

        log.info(
                "REST request: Assign providers to Admin. adminPublicId={}",
                request.getAdminPublicId()
        );

        AdminProviderAssignmentListResponse response =
                assignmentService.assignProviders(request);

        return ResponseBuilder.success(
                response,
                "Admin provider assignments saved successfully."
        );
    }


    // =========================================================
    // GET ASSIGNMENTS FOR ADMIN - SUPER ADMIN
    // =========================================================

    @Operation(
            summary = "Get provider assignments for an Admin"
    )
    @GetMapping("/admins/{adminPublicId}/assignments")
    public ResponseEntity<ApiResponse<AdminProviderAssignmentListResponse>>
    getAssignments(
            @PathVariable String adminPublicId) {

        AdminProviderAssignmentListResponse response =
                assignmentService.getAssignmentsForAdmin(
                        adminPublicId
                );

        return ResponseBuilder.success(
                response,
                "Admin provider assignments fetched successfully."
        );
    }


    // =========================================================
    // GET MY ASSIGNMENTS - ADMIN
    // =========================================================

    @Operation(
            summary = "Get providers assigned to logged-in Admin"
    )
    @GetMapping("/my-assignments")
    public ResponseEntity<ApiResponse<AdminProviderAssignmentListResponse>>
    getMyAssignments() {

        return ResponseBuilder.success(
                assignmentService.getMyAssignments(),
                "Your provider assignments fetched successfully."
        );
    }


    // =========================================================
    // GET MODELS ASSIGNED TO LOGGED-IN ADMIN
    // =========================================================

    @Operation(
            summary = "Get models available to logged-in Admin"
    )
    @GetMapping("/my-assignments/models")
    public ResponseEntity<ApiResponse<List<AiProviderModelResponse>>>
    getMyAssignedModels(

            @RequestParam String providerPublicId,

            @RequestParam AiServiceType serviceType) {

        return ResponseBuilder.success(
                assignmentService.getMyAssignedModels(
                        providerPublicId,
                        serviceType
                ),
                "Assigned provider models fetched successfully."
        );
    }


    // =========================================================
    // REVOKE ASSIGNMENT - SUPER ADMIN
    // =========================================================

    @Operation(
            summary = "Revoke provider assignment"
    )
    @DeleteMapping("/admin-assignments/{assignmentPublicId}")
    public ResponseEntity<ApiResponse<Void>> revokeAssignment(
            @PathVariable String assignmentPublicId) {

        assignmentService.revokeAssignment(
                assignmentPublicId
        );

        return ResponseBuilder.success(
                null,
                "Provider assignment revoked successfully."
        );
    }

    // =========================================================
// GET ACTIVE ADMINS FOR PROVIDER ASSIGNMENT
// SUPER ADMIN ONLY
// =========================================================

    @Operation(
            summary = "Get active Admin users for provider assignment"
    )
    @GetMapping("/assignable-admins")
    public ResponseEntity<ApiResponse<List<AssignableAdminResponse>>>
    getAssignableAdmins() {

        log.info(
                "REST request: Fetch active Admin users for provider assignment."
        );

        return ResponseBuilder.success(
                assignmentService.getAssignableAdmins(),
                "Assignable Admin users fetched successfully."
        );
    }

    @Operation(
            summary = "Get all Admins with their assigned AI providers"
    )
    @GetMapping("/admins/assignments")
    public ResponseEntity<ApiResponse<List<AdminProviderOverviewResponse>>>
    getAllAdminProviderAssignments() {

        log.info("REST request: Fetch all Admins with provider assignments.");

        return ResponseBuilder.success(
                assignmentService.getAllAdminProviderAssignments(),
                "Admin provider overview fetched successfully."
        );
    }
}