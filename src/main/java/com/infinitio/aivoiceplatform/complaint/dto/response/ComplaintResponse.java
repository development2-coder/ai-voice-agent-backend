package com.infinitio.aivoiceplatform.complaint.dto.response;

import com.fasterxml.jackson.databind.JsonNode;
import com.infinitio.aivoiceplatform.complaint.constant.ComplaintPriority;
import com.infinitio.aivoiceplatform.complaint.constant.ComplaintStatus;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
public class ComplaintResponse {

    private String publicId;
    private String complaintNumber;

    private String department;

    private String customerName;
    private String customerMobile;

    private String subject;
    private String description;
    private String conversationSummary;

    private JsonNode customerInputs;
    private JsonNode transcript;

    private String callSessionPublicId;

    private String assignedSupervisorPublicId;
    private String assignedSupervisorName;

    private ComplaintStatus status;
    private ComplaintPriority priority;

    private LocalDateTime assignedAt;
    private LocalDateTime acceptedAt;
    private LocalDateTime resolvedAt;
    private LocalDateTime createdAt;
}