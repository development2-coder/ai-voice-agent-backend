package com.infinitio.aivoiceplatform.phonenumber.service.impl;

import com.infinitio.aivoiceplatform.agent.entity.Agent;
import com.infinitio.aivoiceplatform.agent.validator.AgentValidator;
import com.infinitio.aivoiceplatform.auth.service.TenantAccessService;
import com.infinitio.aivoiceplatform.common.dto.PageResponse;
import com.infinitio.aivoiceplatform.exception.BadRequestException;
import com.infinitio.aivoiceplatform.exception.ForbiddenException;
import com.infinitio.aivoiceplatform.organization.tenant.entity.Tenant;
import com.infinitio.aivoiceplatform.organization.tenant.validator.TenantValidator;
import com.infinitio.aivoiceplatform.phonenumber.constant.PhoneNumberMessages;
import com.infinitio.aivoiceplatform.phonenumber.dto.request.CreatePhoneNumberRequest;
import com.infinitio.aivoiceplatform.phonenumber.dto.request.UpdatePhoneNumberRequest;
import com.infinitio.aivoiceplatform.phonenumber.dto.response.PhoneNumberResponse;
import com.infinitio.aivoiceplatform.phonenumber.entity.PhoneNumber;
import com.infinitio.aivoiceplatform.phonenumber.mapper.PhoneNumberMapper;
import com.infinitio.aivoiceplatform.phonenumber.repository.PhoneNumberRepository;
import com.infinitio.aivoiceplatform.phonenumber.service.PhoneNumberService;
import com.infinitio.aivoiceplatform.phonenumber.validator.PhoneNumberValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service implementation for phone-number management.
 *
 * Applies RBAC-adjacent tenant isolation through TenantAccessService.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class PhoneNumberServiceImpl implements PhoneNumberService {

    private static final Integer NOT_DELETED = 0;

    private final PhoneNumberRepository phoneNumberRepository;

    private final PhoneNumberMapper phoneNumberMapper;

    private final PhoneNumberValidator phoneNumberValidator;

    private final AgentValidator agentValidator;

    private final TenantAccessService tenantAccessService;

    private final TenantValidator tenantValidator;

    /**
     * Creates a phone number for an accessible agent.
     *
     * @param request create request
     * @return created phone number
     */
    @Override
    public PhoneNumberResponse create(
            CreatePhoneNumberRequest request) {

        if (!tenantAccessService.isSuperAdmin()) {
            throw new ForbiddenException(
                    "Only SUPER_ADMIN can register phone numbers."
            );
        }

        phoneNumberValidator.validateForCreate(request);

        if (request.getTenantPublicId() == null
                || request.getTenantPublicId().isBlank()) {
            throw new BadRequestException(
                    "Client is required."
            );
        }

        Tenant tenant = tenantValidator.validateAndGet(
                request.getTenantPublicId().trim()
        );

        PhoneNumber phoneNumber =
                phoneNumberMapper.toEntity(request);

        phoneNumber.setTenant(tenant);
        phoneNumber.setAgent(null);
        phoneNumber.setCreatedBy(requireCurrentUserId());

        PhoneNumber savedPhoneNumber =
                phoneNumberRepository.save(phoneNumber);

        log.info(
                "Phone number created for tenant. Public ID: {}, Tenant: {}",
                savedPhoneNumber.getPublicId(),
                tenant.getPublicId()
        );

        return phoneNumberMapper.toResponse(savedPhoneNumber);
    }

    /**
     * Updates a phone number only when both the existing number
     * and the target agent belong to an accessible tenant.
     *
     * @param request update request
     * @return updated phone number
     */
    @Override
    public PhoneNumberResponse update(
            UpdatePhoneNumberRequest request) {

        if (request == null) {
            throw new BadRequestException(
                    "Phone number update request is required."
            );
        }

        if (!tenantAccessService.isSuperAdmin()) {
            throw new ForbiddenException(
                    "Only SUPER_ADMIN can update phone numbers."
            );
        }

        phoneNumberValidator.validateForUpdate(request);

        PhoneNumber existingPhoneNumber =
                phoneNumberValidator.validateAndGet(
                        request.getPublicId()
                );

        Tenant targetTenant = tenantValidator.validateAndGet(
                request.getTenantPublicId().trim()
        );

        Tenant existingTenant = existingPhoneNumber.getTenant();

        boolean tenantChanged =
                existingTenant == null
                        || !existingTenant.getId()
                        .equals(targetTenant.getId());

        phoneNumberMapper.updateEntity(
                request,
                existingPhoneNumber
        );

        existingPhoneNumber.setTenant(targetTenant);

        // An agent belonging to the old client must not remain assigned
        // after the phone number is allocated to a different client.
        if (tenantChanged) {
            existingPhoneNumber.setAgent(null);
        }

        existingPhoneNumber.setUpdatedBy(requireCurrentUserId());

        PhoneNumber savedPhoneNumber =
                phoneNumberRepository.save(existingPhoneNumber);

        log.info(
                "Phone number updated. Public ID: {}, Tenant: {}",
                savedPhoneNumber.getPublicId(),
                targetTenant.getPublicId()
        );

        return phoneNumberMapper.toResponse(savedPhoneNumber);
    }

    /**
     * Fetches a phone number after validating tenant access.
     *
     * @param publicId phone-number public ID
     * @return phone-number response
     */
    @Override
    @Transactional(readOnly = true)
    public PhoneNumberResponse getByPublicId(String publicId) {

        PhoneNumber phoneNumber =
                phoneNumberValidator.validateAndGet(publicId);

//        tenantAccessService.validateAgentAccess(
//                phoneNumber.getAgent()
//        );

        validatePhoneNumberAccess(phoneNumber);

        return phoneNumberMapper.toResponse(phoneNumber);
    }

    /**
     * Lists phone numbers visible to the current user.
     *
     * SUPER_ADMIN can list across tenants. ADMIN and USER are
     * restricted to records belonging to their current tenant.
     *
     * @param page zero-based page number
     * @param size page size
     * @return tenant-scoped phone-number page
     */
    @Override
    @Transactional(readOnly = true)
    public PageResponse<PhoneNumberResponse> getAll(
            int page,
            int size) {

        if (page < 0) {
            throw new BadRequestException(
                    "Page number cannot be negative."
            );
        }

        if (size < 1 || size > 200) {
            throw new BadRequestException(
                    "Page size must be between 1 and 200."
            );
        }

        PageRequest pageable = PageRequest.of(page, size);

        Page<PhoneNumber> result;

        if (tenantAccessService.isSuperAdmin()) {
            result = phoneNumberRepository.findByIsDeleted(
                    NOT_DELETED,
                    pageable
            );
        } else {
            Long tenantId =
                    tenantAccessService.getCurrentTenantId();

            if (tenantId == null) {
                throw new ForbiddenException(
                        "Current user's tenant is unavailable."
                );
            }

            result = phoneNumberRepository
                    .findByTenant_IdAndIsDeleted(
                            tenantId,
                            NOT_DELETED,
                            pageable
                    );
        }

        return PageResponse.<PhoneNumberResponse>builder()
                .content(
                        result.getContent()
                                .stream()
                                .map(phoneNumberMapper::toResponse)
                                .toList()
                )
                .pageNumber(result.getNumber())
                .pageSize(result.getSize())
                .totalPages(result.getTotalPages())
                .totalElements(result.getTotalElements())
                .first(result.isFirst())
                .last(result.isLast())
                .build();
    }

    @Override
    public PhoneNumberResponse assignToAgent(
            String publicId,
            String agentPublicId) {

        if (agentPublicId == null || agentPublicId.isBlank()) {
            throw new BadRequestException(
                    "Agent is required."
            );
        }

        PhoneNumber phoneNumber =
                phoneNumberValidator.validateAndGet(publicId);

        validatePhoneNumberAccess(phoneNumber);

        Agent agent = agentValidator.validateAndGet(
                agentPublicId.trim()
        );

        tenantAccessService.validateAgentAccess(agent);

        if (phoneNumber.getTenant() == null
                || agent.getTenant() == null
                || !phoneNumber.getTenant().getId()
                .equals(agent.getTenant().getId())) {
            throw new ForbiddenException(
                    "You can assign only phone numbers allocated to your client."
            );
        }

        phoneNumber.setAgent(agent);
        phoneNumber.setUpdatedBy(requireCurrentUserId());

        PhoneNumber savedPhoneNumber =
                phoneNumberRepository.save(phoneNumber);

        log.info(
                "Phone number {} assigned to agent {}",
                savedPhoneNumber.getPublicId(),
                agent.getPublicId()
        );

        return phoneNumberMapper.toResponse(savedPhoneNumber);
    }

    /**
     * Soft-deletes a phone number after checking tenant access.
     *
     * @param publicId phone-number public ID
     */
    @Override
    public void delete(String publicId) {

        PhoneNumber phoneNumber =
                getAuthorizedPhoneNumber(publicId);

        phoneNumber.markAsDeleted(requireCurrentUserId());

        phoneNumberRepository.save(phoneNumber);

        log.info("Phone number deleted. Public ID: {}", publicId);
    }

    /**
     * Activates a phone number after checking tenant access.
     *
     * @param publicId phone-number public ID
     */
    @Override
    public void activate(String publicId) {

        PhoneNumber phoneNumber =
                getAuthorizedPhoneNumber(publicId);

        phoneNumber.activate(requireCurrentUserId());

        phoneNumberRepository.save(phoneNumber);

        log.info("Phone number activated. Public ID: {}", publicId);
    }

    /**
     * Deactivates a phone number after checking tenant access.
     *
     * @param publicId phone-number public ID
     */
    @Override
    public void deactivate(String publicId) {

        PhoneNumber phoneNumber =
                getAuthorizedPhoneNumber(publicId);

        phoneNumber.deactivate(requireCurrentUserId());

        phoneNumberRepository.save(phoneNumber);

        log.info("Phone number deactivated. Public ID: {}", publicId);
    }

    /**
     * Retrieves a phone number and validates its agent's tenant.
     *
     * @param publicId phone-number public ID
     * @return authorized phone number
     */
    private PhoneNumber getAuthorizedPhoneNumber(
            String publicId) {

        PhoneNumber phoneNumber =
                phoneNumberValidator.validateAndGet(publicId);

        validatePhoneNumberAccess(phoneNumber);

        return phoneNumber;
    }

    private void validatePhoneNumberAccess(
            PhoneNumber phoneNumber) {

        if (tenantAccessService.isSuperAdmin()) {
            return;
        }

        Long currentTenantId =
                tenantAccessService.getCurrentTenantId();

        if (currentTenantId == null
                || phoneNumber.getTenant() == null
                || !currentTenantId.equals(
                phoneNumber.getTenant().getId())) {
            throw new ForbiddenException(
                    "You cannot access a phone number allocated to another client."
            );
        }
    }

    private void validatePhoneNumberTenant(
            PhoneNumber phoneNumber,
            Agent agent) {

        if (phoneNumber == null
                || phoneNumber.getTenant() == null
                || agent == null
                || agent.getTenant() == null
                || !phoneNumber.getTenant().getId()
                .equals(agent.getTenant().getId())) {

            throw new ForbiddenException(
                    "The selected phone number is not allocated to this client."
            );
        }
    }

    /**
     * Returns the authenticated user's database ID.
     * Management operations must not silently fall back to a
     * hardcoded system-user ID.
     *
     * @return current user database ID
     */
    private Long requireCurrentUserId() {

        Long currentUserId =
                tenantAccessService.getCurrentUserId();

        if (currentUserId == null) {
            throw new ForbiddenException(
                    "Authenticated user information is unavailable."
            );
        }

        return currentUserId;
    }
}