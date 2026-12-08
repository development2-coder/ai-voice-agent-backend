package com.infinitio.aivoiceplatform.flow.repository;

import com.infinitio.aivoiceplatform.flow.constant.FlowStatus;
import com.infinitio.aivoiceplatform.flow.entity.Flow;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FlowRepository
        extends JpaRepository<Flow, Long> {

    @EntityGraph(attributePaths = {"agent"})
    Optional<Flow> findByPublicIdAndIsDeleted(
            String publicId,
            Integer isDeleted
    );

    Page<Flow> findByIsDeleted(
            Integer isDeleted,
            Pageable pageable
    );

    boolean existsByAgentIdAndNameAndIsDeleted(
            Long agentId,
            String name,
            Integer isDeleted
    );

    boolean existsByAgentIdAndNameAndIsDeletedAndPublicIdNot(
            Long agentId,
            String name,
            Integer isDeleted,
            String publicId
    );

    boolean existsByAgentIdAndNameAndIsDeletedAndPublicIdNotAndStatus(
            Long agentId,
            String name,
            Integer isDeleted,
            String publicId,
            FlowStatus status
    );

    /**
     * Finds the active Flow belonging to an Agent.
     *
     * @param agentId Agent database identifier
     * @param isDeleted soft-delete flag
     * @return active Flow
     */
    Optional<Flow> findFirstByAgentIdAndIsDeletedOrderByVersionDesc(
            Long agentId,
            Integer isDeleted
    );

    List<Flow> findAllByAgentIdAndIsDeleted(
            Long agentId,
            Integer isDeleted
    );

    @Query("""
        select a.publicId
        from Flow f
        join f.agent a
        where f.publicId = :publicId
          and f.isDeleted = :isDeleted
        """)
    Optional<String> findAgentPublicIdByPublicIdAndIsDeleted(
            @Param("publicId") String publicId,
            @Param("isDeleted") Integer isDeleted
    );


    Optional<Flow> findFirstByAgentIdAndStatusAndIsDeletedOrderByVersionDesc(
            Long agentId,
            FlowStatus status,
            Integer isDeleted
    );
}