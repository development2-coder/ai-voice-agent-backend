package com.infinitio.aivoiceplatform.telephony.service.impl;

import com.infinitio.aivoiceplatform.telephony.repository
        .TransferAssignmentCursorRepository;

import com.infinitio.aivoiceplatform.telephony.service
        .SupervisorAssignmentService;

import com.infinitio.aivoiceplatform.user.entity.User;
import com.infinitio.aivoiceplatform.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SupervisorAssignmentServiceImpl
        implements SupervisorAssignmentService {

    private final UserRepository userRepository;

    private final TransferAssignmentCursorRepository cursorRepository;

    @Override
    @Transactional
    public String assignSupervisor(
            String tenantId,
            String department) {

        if (tenantId == null || tenantId.isBlank()
                || department == null || department.isBlank()) {

            throw new IllegalArgumentException(
                    "Tenant and supervisor department are required."
            );
        }

        List<User> supervisors =
                userRepository.findEligibleSupervisors(
                        tenantId,
                        department
                );

        if (supervisors.isEmpty()) {
            log.warn(
                    "No eligible supervisor found. tenant={}, department={}",
                    tenantId,
                    department
            );

            return null;
        }

        cursorRepository.initializeCursor(
                tenantId,
                department
        );

        var cursor =
                cursorRepository.findForUpdate(
                        tenantId,
                        department
                ).orElseThrow(() ->
                        new IllegalStateException(
                                "Supervisor assignment cursor not found."
                        )
                );

        Long lastUserId = cursor.getLastUserId();

        int nextIndex = 0;

        if (lastUserId != null) {

            for (int i = 0; i < supervisors.size(); i++) {

                if (supervisors.get(i).getId()
                        .equals(lastUserId)) {

                    nextIndex = (i + 1) % supervisors.size();
                    break;
                }
            }
        }

        User selected = supervisors.get(nextIndex);

        cursor.setLastUserId(selected.getId());

        cursorRepository.save(cursor);

        log.info(
                "Supervisor selected. tenant={}, department={}, userId={}",
                tenantId,
                department,
                selected.getPublicId()
        );

        return selected.getMobileNumber();
    }
}