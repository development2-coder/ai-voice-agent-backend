package com.infinitio.aivoiceplatform.complaint.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.auth.service.CurrentUserService;
import com.infinitio.aivoiceplatform.complaint.constant.ComplaintStatus;
import com.infinitio.aivoiceplatform.complaint.dto.response.ComplaintResponse;
import com.infinitio.aivoiceplatform.complaint.entity.Complaint;
import com.infinitio.aivoiceplatform.complaint.repository.ComplaintRepository;
import com.infinitio.aivoiceplatform.complaint.service.ComplaintQueryService;
import com.infinitio.aivoiceplatform.user.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ComplaintQueryServiceImpl
        implements ComplaintQueryService {

    private static final Integer NOT_DELETED = 0;

    private final ComplaintRepository complaintRepository;
    private final CurrentUserService currentUserService;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(readOnly = true)
    public List<ComplaintResponse> getVisibleComplaints() {

        User currentUser = currentUserService.getCurrentUser();

        List<Complaint> complaints;

        if (currentUserService.isSuperAdmin()) {

            complaints = complaintRepository
                    .findByIsDeletedOrderByCreatedAtDesc(
                            NOT_DELETED
                    );

        } else {

            String tenantPublicId =
                    currentUserService.getCurrentTenantPublicId();

            if (currentUserService.isAdmin()) {

                complaints = complaintRepository
                        .findByTenant_PublicIdAndIsDeletedOrderByCreatedAtDesc(
                                tenantPublicId,
                                NOT_DELETED
                        );

            } else if (currentUserService.isSupervisor()) {

                complaints = complaintRepository
                        .findByAssignedSupervisor_PublicIdAndTenant_PublicIdAndIsDeletedOrderByCreatedAtDesc(
                                currentUser.getPublicId(),
                                tenantPublicId,
                                NOT_DELETED
                        );

            } else {

                throw new AccessDeniedException(
                        "You are not authorized to view complaints."
                );
            }
        }

        return complaints.stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ComplaintResponse getByPublicId(String publicId) {

        Complaint complaint = findComplaint(publicId);

        validateReadAccess(complaint);

        return toResponse(complaint);
    }

    @Override
    public ComplaintResponse accept(String publicId) {

        Complaint complaint = findComplaint(publicId);

        validateAssignedSupervisor(complaint);

        if (complaint.getStatus() != ComplaintStatus.ASSIGNED) {
            throw new IllegalStateException(
                    "Only assigned complaints can be accepted."
            );
        }

        complaint.setStatus(ComplaintStatus.ACCEPTED);
        complaint.setAcceptedAt(LocalDateTime.now());
        complaint.setUpdatedBy(currentUserService.getCurrentUserId());

        return toResponse(
                complaintRepository.save(complaint)
        );
    }

    @Override
    public ComplaintResponse resolve(String publicId) {

        Complaint complaint = findComplaint(publicId);

        validateAssignedSupervisor(complaint);

        if (complaint.getStatus() == ComplaintStatus.RESOLVED
                || complaint.getStatus() == ComplaintStatus.CLOSED) {

            throw new IllegalStateException(
                    "Complaint is already resolved or closed."
            );
        }

        complaint.setStatus(ComplaintStatus.RESOLVED);
        complaint.setResolvedAt(LocalDateTime.now());
        complaint.setUpdatedBy(currentUserService.getCurrentUserId());

        return toResponse(
                complaintRepository.save(complaint)
        );
    }

    @Override
    public ComplaintResponse updateStatus(
            String publicId,
            ComplaintStatus status) {

        if (status == null) {
            throw new IllegalArgumentException(
                    "Complaint status is required."
            );
        }

        Complaint complaint = findComplaint(publicId);

        validateReadAccess(complaint);

        /*
         * Admin and Super Admin can manage tenant complaints.
         * A Supervisor can only update a complaint assigned to them.
         */
        if (!currentUserService.isAdmin()
                && !currentUserService.isSuperAdmin()) {
            validateAssignedSupervisor(complaint);
        }

        complaint.setStatus(status);

        if (status == ComplaintStatus.ACCEPTED
                && complaint.getAcceptedAt() == null) {
            complaint.setAcceptedAt(LocalDateTime.now());
        }

        if (status == ComplaintStatus.RESOLVED
                || status == ComplaintStatus.CLOSED) {
            complaint.setResolvedAt(LocalDateTime.now());
        }

        complaint.setUpdatedBy(currentUserService.getCurrentUserId());

        return toResponse(
                complaintRepository.save(complaint)
        );
    }

    private Complaint findComplaint(String publicId) {

        if (publicId == null || publicId.isBlank()) {
            throw new IllegalArgumentException(
                    "Complaint public ID is required."
            );
        }

        return complaintRepository
                .findByPublicIdAndIsDeleted(
                        publicId,
                        NOT_DELETED
                )
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Complaint not found."
                        )
                );
    }

    private void validateReadAccess(Complaint complaint) {

        if (currentUserService.isSuperAdmin()) {
            return;
        }

        String currentTenant =
                currentUserService.getCurrentTenantPublicId();

        if (complaint.getTenant() == null
                || !currentTenant.equals(
                complaint.getTenant().getPublicId()
        )) {

            throw new AccessDeniedException(
                    "You cannot access complaints from another tenant."
            );
        }

        if (currentUserService.isAdmin()) {
            return;
        }

        validateAssignedSupervisor(complaint);
    }

    private void validateAssignedSupervisor(Complaint complaint) {

        if (!currentUserService.isSupervisor()) {
            throw new AccessDeniedException(
                    "Only the assigned Supervisor can perform this action."
            );
        }

        String currentUserPublicId =
                currentUserService.getCurrentUserPublicId();

        if (complaint.getAssignedSupervisor() == null
                || !currentUserPublicId.equals(
                complaint.getAssignedSupervisor().getPublicId()
        )) {

            throw new AccessDeniedException(
                    "This complaint is not assigned to you."
            );
        }

        if (!complaint.getTenant().getPublicId().equals(
                currentUserService.getCurrentTenantPublicId()
        )) {
            throw new AccessDeniedException(
                    "You cannot access complaints from another tenant."
            );
        }
    }

    private ComplaintResponse toResponse(Complaint complaint) {

        return ComplaintResponse.builder()
                .publicId(complaint.getPublicId())
                .complaintNumber(complaint.getComplaintNumber())
                .department(complaint.getDepartment())
                .customerName(complaint.getCustomerName())
                .customerMobile(complaint.getCustomerMobile())
                .subject(complaint.getSubject())
                .description(complaint.getDescription())
                .conversationSummary(complaint.getConversationSummary())
                .customerInputs(parseJson(complaint.getCustomerInputs()))
                .transcript(parseJson(complaint.getTranscript()))
                .callSessionPublicId(complaint.getCallSessionPublicId())
                .assignedSupervisorPublicId(
                        complaint.getAssignedSupervisor() == null
                                ? null
                                : complaint.getAssignedSupervisor().getPublicId()
                )
                .assignedSupervisorName(
                        complaint.getAssignedSupervisor() == null
                                ? null
                                : complaint.getAssignedSupervisor().getFullName()
                )
                .status(complaint.getStatus())
                .priority(complaint.getPriority())
                .assignedAt(complaint.getAssignedAt())
                .acceptedAt(complaint.getAcceptedAt())
                .resolvedAt(complaint.getResolvedAt())
                .createdAt(complaint.getCreatedAt())
                .build();
    }

    private JsonNode parseJson(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        try {
            return objectMapper.readTree(value);
        } catch (Exception exception) {
            log.warn("Unable to parse complaint JSON field.", exception);
            return objectMapper.getNodeFactory().nullNode();
        }
    }
}