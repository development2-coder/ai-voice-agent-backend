
package com.infinitio.aivoiceplatform.complaint.dto.request;

import com.infinitio.aivoiceplatform.complaint.constant.ComplaintPriority;

import jakarta.validation.constraints.NotBlank;

import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.util.Map;

@Getter
@Setter
@NoArgsConstructor
public class CreateCallComplaintRequest {

    @NotBlank
    private String callId;

    @NotBlank
    private String department;

    private String customerName;

    private String customerMobile;

    @NotBlank
    private String subject;

    private String description;

    private String conversationSummary;

    private Map<String, Object> customerInputs;

    private ComplaintPriority priority;
}
