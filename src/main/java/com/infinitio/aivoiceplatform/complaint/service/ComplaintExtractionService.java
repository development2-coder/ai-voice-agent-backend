package com.infinitio.aivoiceplatform.complaint.service;

import java.util.List;
import java.util.Map;

import com.infinitio.aivoiceplatform.callsession.dto.CallConversationMessageDto;

public interface ComplaintExtractionService {

    ExtractedComplaintDetails extract(
            String callId,
            List<CallConversationMessageDto> transcript
    );

    record ExtractedComplaintDetails(
            String customerName,
            String customerMobile,
            String subject,
            String description,
            String conversationSummary,
            String department,
            String priority,
            Map<String, Object> customerInputs
    ) {
    }
}