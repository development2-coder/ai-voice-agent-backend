
package com.infinitio.aivoiceplatform.complaint.service;

import com.infinitio.aivoiceplatform.complaint.dto.request.CreateCallComplaintRequest;
import com.infinitio.aivoiceplatform.complaint.entity.Complaint;

public interface ComplaintService {

    Complaint createFromCall(CreateCallComplaintRequest request);

}
