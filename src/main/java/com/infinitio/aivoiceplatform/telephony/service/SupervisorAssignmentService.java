package com.infinitio.aivoiceplatform.telephony.service;

public interface SupervisorAssignmentService {

    String assignSupervisor(
            String tenantId,
            String department
    );
}