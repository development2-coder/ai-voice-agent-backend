package com.infinitio.aivoiceplatform.knowledgebase.repository;

import com.infinitio.aivoiceplatform.knowledgebase.entity.KnowledgeBaseSource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface KnowledgeBaseSourceRepository
        extends JpaRepository<KnowledgeBaseSource, Long> {

    Optional<KnowledgeBaseSource> findByPublicIdAndIsDeleted(
            String publicId,
            Integer isDeleted
    );

    List<KnowledgeBaseSource>
    findByKnowledgeBase_PublicIdAndIsDeletedOrderByCreatedAtDesc(
            String knowledgeBasePublicId,
            Integer isDeleted
    );
}