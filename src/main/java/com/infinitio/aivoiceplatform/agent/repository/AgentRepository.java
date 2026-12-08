package com.infinitio.aivoiceplatform.agent.repository;

import com.infinitio.aivoiceplatform.agent.entity.Agent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.EntityGraph;
import java.util.List;
import java.util.Optional;

@Repository
public interface AgentRepository
        extends JpaRepository<Agent, Long> {

    // =========================================================
    // FIND
    // =========================================================

    Optional<Agent> findByPublicId(
            String publicId
    );

    @EntityGraph(attributePaths = {"tenant"})
    Optional<Agent> findByPublicIdAndIsDeleted(
            String publicId,
            Integer isDeleted
    );


    // =========================================================
    // CREATE VALIDATION
    // =========================================================

    boolean existsByAgentCodeAndTenantIdAndIsDeleted(
            String agentCode,
            Long tenantId,
            Integer isDeleted
    );

    boolean existsByAgentNameAndTenantIdAndIsDeleted(
            String agentName,
            Long tenantId,
            Integer isDeleted
    );


    // =========================================================
    // UPDATE VALIDATION
    // =========================================================

    boolean existsByAgentCodeAndTenantIdAndIsDeletedAndPublicIdNot(
            String agentCode,
            Long tenantId,
            Integer isDeleted,
            String publicId
    );

    boolean existsByAgentNameAndTenantIdAndIsDeletedAndPublicIdNot(
            String agentName,
            Long tenantId,
            Integer isDeleted,
            String publicId
    );


    // =========================================================
    // PAGINATION
    // =========================================================

    List<Agent> findByIsDeleted(Integer isDeleted);

    Optional<Agent> findByTenant_IdAndPublicIdAndIsDeleted(
            Long tenantId,
            String publicId,
            Integer isDeleted
    );

    List<Agent> findByTenant_IdAndIsDeleted(
            Long tenantId,
            Integer isDeleted
    );


    @Query("""
        select t.publicId
        from Agent a
        join a.tenant t
        where a.publicId = :publicId
          and a.isDeleted = :isDeleted
        """)
    Optional<String> findTenantPublicIdByPublicIdAndIsDeleted(
            @Param("publicId") String publicId,
            @Param("isDeleted") Integer isDeleted
    );
}