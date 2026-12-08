
package com.infinitio.aivoiceplatform.complaint.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.infinitio.aivoiceplatform.call.entity.Call;
import com.infinitio.aivoiceplatform.call.repository.CallRepository;

import com.infinitio.aivoiceplatform.callsession.entity.CallSession;
import com.infinitio.aivoiceplatform.callsession.repository.CallSessionRepository;
import com.infinitio.aivoiceplatform.callsession.service.CallSessionConversationService;

import com.infinitio.aivoiceplatform.complaint.constant.ComplaintPriority;
import com.infinitio.aivoiceplatform.complaint.constant.ComplaintStatus;
import com.infinitio.aivoiceplatform.complaint.dto.request.CreateCallComplaintRequest;
import com.infinitio.aivoiceplatform.complaint.entity.Complaint;
import com.infinitio.aivoiceplatform.complaint.repository.ComplaintRepository;
import com.infinitio.aivoiceplatform.complaint.service.ComplaintService;
import com.infinitio.aivoiceplatform.complaint.service.DepartmentRoundRobinService;
import com.infinitio.aivoiceplatform.callsession.dto.CallConversationMessageDto;
import com.infinitio.aivoiceplatform.complaint.service.ComplaintExtractionService;
import com.infinitio.aivoiceplatform.complaint.service.ComplaintExtractionService.ExtractedComplaintDetails;

import java.util.LinkedHashMap;
import com.infinitio.aivoiceplatform.organization.tenant.entity.Tenant;
import com.infinitio.aivoiceplatform.organization.tenant.repository.TenantRepository;

import com.infinitio.aivoiceplatform.user.entity.User;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ComplaintServiceImpl implements ComplaintService {

    private static final Integer NOT_DELETED = 0;

    private final CallRepository callRepository;
    private final CallSessionRepository callSessionRepository;
    private final TenantRepository tenantRepository;
    private final ComplaintRepository complaintRepository;

    private final CallSessionConversationService conversationService;
    private final ComplaintExtractionService extractionService;
    private final DepartmentRoundRobinService roundRobinService;

    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public Complaint createFromCall(CreateCallComplaintRequest request) {

        validateRequest(request);

        Call call = callRepository.findByPublicIdAndIsDeleted(
                        request.getCallId(),
                        NOT_DELETED
                )
                .orElseThrow(() ->
                        new IllegalArgumentException("Call not found.")
                );

        // Return the existing complaint instead of allocating again.
        var existingComplaint =
                complaintRepository.findByCall_PublicIdAndIsDeleted(
                        call.getPublicId(),
                        NOT_DELETED
                );

        if (existingComplaint.isPresent()) {
            log.info(
                    "Returning existing complaint for call. callId={}, complaintNumber={}",
                    call.getPublicId(),
                    existingComplaint.get().getComplaintNumber()
            );

            return existingComplaint.get();
        }

        CallSession callSession = callSessionRepository
                .findByCallIdAndIsDeleted(
                        call.getPublicId(),
                        NOT_DELETED
                )
                .orElseThrow(() ->
                        new IllegalStateException("Call session not found.")
                );

        Tenant tenant = tenantRepository
                .findByPublicIdAndIsDeleted(
                        callSession.getTenantId(),
                        NOT_DELETED
                )
                .orElseThrow(() ->
                        new IllegalStateException("Call tenant not found.")
                );

        // Read transcript only once.
        List<CallConversationMessageDto> transcriptMessages =
                conversationService.getConversationMessages(
                        call.getPublicId()
                );

        String transcriptJson = serializeJson(transcriptMessages);

        // Extract details not already collected by User Input.
        ExtractedComplaintDetails extracted =
                extractionService.extract(
                        call.getPublicId(),
                        transcriptMessages
                );

        // Merge extracted values with explicit User Input values.
        // Explicit User Input values take precedence.
        Map<String, Object> mergedInputs = new LinkedHashMap<>();

        if (extracted != null && extracted.customerInputs() != null) {
            mergedInputs.putAll(extracted.customerInputs());
        }

        if (request.getCustomerInputs() != null) {
            mergedInputs.putAll(request.getCustomerInputs());
        }

        String customerName = firstNonBlank(
                request.getCustomerName(),
                extracted == null ? null : extracted.customerName(),
                getInputValue(mergedInputs, "customerName")
        );

        String customerMobile = firstNonBlank(
                request.getCustomerMobile(),
                extracted == null ? null : extracted.customerMobile(),
                getInputValue(mergedInputs, "customerMobile"),
                resolveCustomerNumber(call)
        );

        if (customerMobile == null) {
            throw new IllegalStateException(
                    "Customer mobile number is unavailable."
            );
        }

        // Department and subject configured in the Transfer node
        // remain authoritative.
        String department = request.getDepartment()
                .trim()
                .toUpperCase(java.util.Locale.ROOT);

        if (department.length() > 150
                || department.contains("\n")
                || department.contains("\r")
                || department.contains(":")) {

            throw new IllegalArgumentException(
                    "Invalid complaint department. Expected a department name only."
            );
        }
        String subject = request.getSubject().trim();

        String description = firstNonBlank(
                extracted == null ? null : extracted.description(),
                getInputValue(mergedInputs, "issueDescription"),
                request.getDescription()
        );

        String summary = firstNonBlank(
                extracted == null ? null : extracted.conversationSummary(),
                request.getConversationSummary()
        );

        ComplaintPriority priority = request.getPriority();

        if (priority == null && extracted != null
                && extracted.priority() != null) {
            try {
                priority = ComplaintPriority.valueOf(
                        extracted.priority().trim().toUpperCase()
                );
            } catch (IllegalArgumentException exception) {
                log.warn(
                        "Invalid extracted priority '{}'. Using MEDIUM.",
                        extracted.priority()
                );
            }
        }

        if (priority == null) {
            priority = ComplaintPriority.MEDIUM;
        }

        // Allocate only after duplicate check and detail extraction.
        // Reuse this year for both the sequence key and the complaint ID.
        int sequenceYear = LocalDate.now().getYear();

        DepartmentRoundRobinService.Assignment allocation =
                roundRobinService.allocate(tenant, department, sequenceYear);

        User supervisor = allocation.supervisor();

        String complaintNumber = generateComplaintNumber(
                tenant,
                department,
                sequenceYear,
                allocation.sequenceNumber()
        );

        Complaint complaint = new Complaint();

        complaint.setComplaintNumber(complaintNumber);
        complaint.setTenant(tenant);
        complaint.setDepartment(department);

        complaint.setCustomerName(customerName);
        complaint.setCustomerMobile(customerMobile.trim());

        complaint.setSubject(subject);
        complaint.setDescription(description);
        complaint.setConversationSummary(summary);

        complaint.setCustomerInputs(serializeJson(mergedInputs));
        complaint.setTranscript(transcriptJson);

        complaint.setCall(call);
        complaint.setCallSessionPublicId(callSession.getPublicId());

        complaint.setAssignedSupervisor(supervisor);

        if (supervisor != null) {
            complaint.setStatus(ComplaintStatus.ASSIGNED);
            complaint.setAssignedAt(LocalDateTime.now());
        } else {
            complaint.setStatus(ComplaintStatus.OPEN);
            complaint.setAssignedAt(null);
        }

        complaint.setPriority(priority);

        if (call.getCreatedBy() == null) {
            throw new IllegalStateException(
                    "Call creator is unavailable; complaint cannot be audited."
            );
        }

        complaint.setCreatedBy(call.getCreatedBy());

        Complaint saved = complaintRepository.saveAndFlush(complaint);

        log.info(
                "Complaint created. complaintNumber={}, callId={}, tenant={}, supervisor={}",
                saved.getComplaintNumber(),
                call.getPublicId(),
                tenant.getPublicId(),
                supervisor != null
                        ? supervisor.getPublicId()
                        : "UNASSIGNED"
        );

        return saved;
    }

    private String firstNonBlank(String... values) {

        if (values == null) {
            return null;
        }

        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }

        return null;
    }

    private String getInputValue(
            Map<String, Object> values,
            String key) {

        if (values == null || values.get(key) == null) {
            return null;
        }

        String value = String.valueOf(values.get(key)).trim();

        return value.isBlank() ? null : value;
    }

    private String resolveCustomerNumber(Call call) {

        if ("INBOUND".equalsIgnoreCase(call.getDirection())) {
            return call.getFromNumber();
        }

        return call.getToNumber();
    }

    private String serializeJson(Object value) {

        if (value == null) {
            return null;
        }

        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(
                    "Unable to serialize complaint data.",
                    exception
            );
        }
    }

    private String generateComplaintNumber(
            Tenant tenant,
            String department,
            int sequenceYear,
            Long sequenceNumber
    ) {

        String tenantName = tenant.getTenantName();
        if (tenantName == null || tenantName.isBlank()) {
            throw new IllegalStateException(
                    "Tenant name is unavailable; complaint number cannot be generated."
            );
        }

        String tenantSlug = normalizeIdentifier(tenantName, "tenant name");

        // Tenant names are not constrained to be unique in the tenant table.
        // Append the stable tenant code only when duplicate names exist, so
        // generated complaint numbers remain globally unique without using DB IDs.
        if (tenantRepository.countByTenantNameIgnoreCaseAndIsDeleted(
                tenantName.trim(), NOT_DELETED) > 1) {
            tenantSlug = tenantSlug + "-" + normalizeIdentifier(
                    tenant.getTenantCode(), "tenant code");
        }

        String departmentCode = toDepartmentCode(department);

        String complaintNumber = String.format(
                java.util.Locale.ROOT,
                "CMP-%s-%s-%04d-%06d",
                tenantSlug,
                departmentCode,
                sequenceYear,
                sequenceNumber
        );

        if (complaintNumber.length() > 255) {
            throw new IllegalStateException(
                    "Generated complaint number exceeds the database column length."
            );
        }

        return complaintNumber;
    }

    /**
     * Converts a display name into a stable, readable ID segment.
     * Example: "Sanmati Bank Ltd." -> "SANMATI-BANK-LTD".
     */
    private String normalizeIdentifier(
            String value,
            String fieldName
    ) {
        String normalized = value.trim()
                .toUpperCase(java.util.Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "-")
                .replaceAll("^-+|-+$", "");

        if (normalized.isBlank()) {
            throw new IllegalStateException(
                    "Invalid " + fieldName + "; cannot generate complaint number."
            );
        }

        return normalized;
    }

    /**
     * Known department labels receive explicit business-friendly codes.
     * Unknown departments use the first four letters of their first word.
     */
    private String toDepartmentCode(String department) {
        String normalized = department.trim()
                .toUpperCase(java.util.Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_+|_+$", "");

        return switch (normalized) {
            case "TECHNICAL_SUPPORT", "TECHNICAL" -> "TECH";
            case "CUSTOMER_SUPPORT", "CUSTOMER_SERVICE" -> "CUST";
            case "BILLING", "ACCOUNTS", "FINANCE" -> "BILL";
            case "HUMAN_RESOURCES", "HR" -> "HR";
            case "SALES" -> "SALE";
            case "IT", "IT_SUPPORT" -> "IT";
            case "OPERATIONS" -> "OPER";
            default -> {
                String firstWord = normalized.split("_")[0];
                String code = firstWord.substring(0, Math.min(4, firstWord.length()));
                if (code.isBlank()) {
                    throw new IllegalArgumentException(
                            "Unable to generate a department code for: " + department
                    );
                }
                yield code;
            }
        };
    }

    private void validateRequest(CreateCallComplaintRequest request) {

        if (request == null) {
            throw new IllegalArgumentException(
                    "Complaint request is required."
            );
        }

        if (request.getCallId() == null || request.getCallId().isBlank()
                || request.getDepartment() == null || request.getDepartment().isBlank()
                || request.getSubject() == null || request.getSubject().isBlank()) {

            throw new IllegalArgumentException(
                    "Call ID, department and subject are required."
            );
        }
    }
}
