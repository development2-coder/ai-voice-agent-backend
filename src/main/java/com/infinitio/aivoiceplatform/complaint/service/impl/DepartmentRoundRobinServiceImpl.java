
package com.infinitio.aivoiceplatform.complaint.service.impl;

import com.infinitio.aivoiceplatform.complaint.entity.ComplaintDepartmentSequence;
import com.infinitio.aivoiceplatform.complaint.repository.ComplaintDepartmentSequenceRepository;
import com.infinitio.aivoiceplatform.complaint.service.DepartmentRoundRobinService;
import com.infinitio.aivoiceplatform.organization.tenant.entity.Tenant;
import com.infinitio.aivoiceplatform.user.entity.User;
import com.infinitio.aivoiceplatform.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class DepartmentRoundRobinServiceImpl
        implements DepartmentRoundRobinService {

    private static final String SUPERVISOR_ROLE_CODE = "SUPERVISOR";

    private final UserRepository userRepository;
    private final ComplaintDepartmentSequenceRepository sequenceRepository;

    @Override
    @Transactional
    public Assignment allocate(Tenant tenant, String department, int sequenceYear) {

        if (tenant == null || tenant.getId() == null) {
            throw new IllegalArgumentException("Tenant is required.");
        }

        if (department == null || department.isBlank()) {
            throw new IllegalArgumentException("Department is required.");
        }

        if (sequenceYear < 2000 || sequenceYear > 9999) {
            throw new IllegalArgumentException("Invalid complaint sequence year.");
        }

        String normalizedDepartment = department.trim()
                .toUpperCase(Locale.ROOT);

        if (normalizedDepartment.length() > 150
                || normalizedDepartment.contains("\n")
                || normalizedDepartment.contains("\r")
                || normalizedDepartment.contains(":")) {
            throw new IllegalArgumentException(
                    "Invalid department. Expected a department name only."
            );
        }

        String departmentKey = normalizedDepartment.toLowerCase(Locale.ROOT);

        log.info(
                "Starting department round-robin allocation. tenant={}, department={}, year={}",
                tenant.getPublicId(), normalizedDepartment, sequenceYear
        );

        sequenceRepository.createIfNotExists(
                tenant.getId(), departmentKey, sequenceYear
        );

        ComplaintDepartmentSequence sequence = sequenceRepository.findForUpdate(
                tenant.getId(), departmentKey, sequenceYear
        ).orElseThrow(() -> new IllegalStateException(
                "Department sequence could not be initialized. tenant="
                        + tenant.getPublicId() + ", department="
                        + normalizedDepartment + ", year=" + sequenceYear
        ));

        List<User> supervisors = userRepository.findEligibleSupervisors(
                tenant.getPublicId(), normalizedDepartment, SUPERVISOR_ROLE_CODE
        );

        log.info(
                "Supervisor allocation lookup. tenant={}, department={}, year={}, eligibleCount={}",
                tenant.getPublicId(), normalizedDepartment, sequenceYear, supervisors.size()
        );

        long nextNumber = sequence.getLastNumber() + 1;
        sequence.setLastNumber(nextNumber);

        if (supervisors.isEmpty()) {
            log.warn(
                    "No eligible supervisors found. Complaint will remain OPEN. tenant={}, department={}, year={}, sequence={}",
                    tenant.getPublicId(), normalizedDepartment, sequenceYear, nextNumber
            );
            sequenceRepository.saveAndFlush(sequence);
            return new Assignment(null, nextNumber);
        }

        int nextIndex = 0;
        if (sequence.getLastAssignedUserId() != null) {
            for (int i = 0; i < supervisors.size(); i++) {
                if (supervisors.get(i).getId().equals(sequence.getLastAssignedUserId())) {
                    nextIndex = (i + 1) % supervisors.size();
                    break;
                }
            }
        }

        User selectedSupervisor = supervisors.get(nextIndex);
        sequence.setLastAssignedUserId(selectedSupervisor.getId());
        sequenceRepository.saveAndFlush(sequence);

        log.info(
                "Supervisor assigned using round-robin. tenant={}, department={}, year={}, supervisor={}, sequence={}",
                tenant.getPublicId(), normalizedDepartment, sequenceYear,
                selectedSupervisor.getPublicId(), nextNumber
        );

        return new Assignment(selectedSupervisor, nextNumber);
    }
}
