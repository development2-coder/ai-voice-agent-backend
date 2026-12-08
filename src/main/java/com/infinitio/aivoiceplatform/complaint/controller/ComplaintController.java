package com.infinitio.aivoiceplatform.complaint.controller;

import com.infinitio.aivoiceplatform.common.dto.ApiResponse;
import com.infinitio.aivoiceplatform.common.util.ResponseBuilder;
import com.infinitio.aivoiceplatform.complaint.constant.ComplaintStatus;
import com.infinitio.aivoiceplatform.complaint.dto.response.ComplaintResponse;
import com.infinitio.aivoiceplatform.complaint.service.ComplaintQueryService;

import com.infi.library.annotation.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/complaints")
@Tag(
        name = "Complaint Management",
        description = "Complaint assignment and management APIs"
)
public class ComplaintController {

    private final ComplaintQueryService complaintQueryService;

    /**
     * Returns complaints visible to the authenticated user.
     *
     * SUPER_ADMIN: all complaints.
     * ADMIN: complaints belonging to the current tenant.
     * SUPERVISOR: complaints assigned to the current Supervisor.
     */
    @Operation(summary = "Get visible complaints")
    @RequiresPermission("COMPLAINT_VIEW")
    @GetMapping
    public ResponseEntity<ApiResponse<List<ComplaintResponse>>> getAll() {

        log.info("REST Request: Get visible complaints");

        List<ComplaintResponse> response =
                complaintQueryService.getVisibleComplaints();

        return ResponseBuilder.success(
                response,
                "Complaints fetched successfully."
        );
    }

    /**
     * Returns complaint details after checking tenant and assignment access.
     */
    @Operation(summary = "Get complaint by public ID")
    @RequiresPermission("COMPLAINT_VIEW")
    @GetMapping("/{publicId}")
    public ResponseEntity<ApiResponse<ComplaintResponse>> getByPublicId(
            @PathVariable String publicId) {

        log.info(
                "REST Request: Get complaint. publicId={}",
                publicId
        );

        ComplaintResponse response =
                complaintQueryService.getByPublicId(publicId);

        return ResponseBuilder.success(
                response,
                "Complaint fetched successfully."
        );
    }

    /**
     * Allows the assigned Supervisor to accept a complaint.
     */
    @Operation(summary = "Accept assigned complaint")
    @RequiresPermission("COMPLAINT_UPDATE")
    @PatchMapping("/{publicId}/accept")
    public ResponseEntity<ApiResponse<ComplaintResponse>> accept(
            @PathVariable String publicId) {

        log.info(
                "REST Request: Accept complaint. publicId={}",
                publicId
        );

        ComplaintResponse response =
                complaintQueryService.accept(publicId);

        return ResponseBuilder.success(
                response,
                "Complaint accepted successfully."
        );
    }

    /**
     * Allows the assigned Supervisor to resolve a complaint.
     */
    @Operation(summary = "Resolve assigned complaint")
    @RequiresPermission("COMPLAINT_UPDATE")
    @PatchMapping("/{publicId}/resolve")
    public ResponseEntity<ApiResponse<ComplaintResponse>> resolve(
            @PathVariable String publicId) {

        log.info(
                "REST Request: Resolve complaint. publicId={}",
                publicId
        );

        ComplaintResponse response =
                complaintQueryService.resolve(publicId);

        return ResponseBuilder.success(
                response,
                "Complaint resolved successfully."
        );
    }

    /**
     * Updates complaint status.
     *
     * Admin/Super Admin can manage complaints within their allowed scope.
     * Supervisor can update only their own assigned complaint.
     */
    @Operation(summary = "Update complaint status")
    @RequiresPermission("COMPLAINT_UPDATE")
    @PatchMapping("/{publicId}/status")
    public ResponseEntity<ApiResponse<ComplaintResponse>> updateStatus(
            @PathVariable String publicId,
            @RequestParam ComplaintStatus status) {

        log.info(
                "REST Request: Update complaint status. publicId={}, status={}",
                publicId,
                status
        );

        ComplaintResponse response =
                complaintQueryService.updateStatus(
                        publicId,
                        status
                );

        return ResponseBuilder.success(
                response,
                "Complaint status updated successfully."
        );
    }
}