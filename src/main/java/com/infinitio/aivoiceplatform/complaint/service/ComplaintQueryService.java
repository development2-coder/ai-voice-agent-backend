package com.infinitio.aivoiceplatform.complaint.service;

import com.infinitio.aivoiceplatform.complaint.constant.ComplaintStatus;
import com.infinitio.aivoiceplatform.complaint.dto.response.ComplaintResponse;

import java.util.List;

public interface ComplaintQueryService {

    List<ComplaintResponse> getVisibleComplaints();

    ComplaintResponse getByPublicId(String publicId);

    ComplaintResponse accept(String publicId);

    ComplaintResponse resolve(String publicId);

    ComplaintResponse updateStatus(
            String publicId,
            ComplaintStatus status
    );
}