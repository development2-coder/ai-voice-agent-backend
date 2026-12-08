package com.infinitio.aivoiceplatform.complaint.service;

import com.infinitio.aivoiceplatform.user.entity.User;
import com.infinitio.aivoiceplatform.organization.tenant.entity.Tenant;

public interface DepartmentRoundRobinService {

    Assignment allocate(
            Tenant tenant,
            String department,
            int sequenceYear
    );

    record Assignment(
            User supervisor,
            Long sequenceNumber
    ) {}
}
