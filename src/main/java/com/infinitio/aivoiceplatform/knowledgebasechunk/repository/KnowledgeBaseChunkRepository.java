package com.infinitio.aivoiceplatform.knowledgebasechunk.repository;

import com.infinitio.aivoiceplatform.knowledgebasechunk.entity.KnowledgeBaseChunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface KnowledgeBaseChunkRepository
        extends JpaRepository<KnowledgeBaseChunk, Long> {

    @Modifying
    @Query("""
            UPDATE KnowledgeBaseChunk c
            SET c.isDeleted = 1,
                c.isActive = 0
            WHERE c.source.id = :sourceId
            """)
    void softDeleteBySourceId(@Param("sourceId") Long sourceId);

    @Query(
            value = """
                    SELECT chunk.*
                    FROM knowledge_base_chunks chunk
                    INNER JOIN knowledge_bases kb
                        ON kb.id = chunk.knowledge_base_id
                    INNER JOIN agents agent
                        ON agent.id = kb.agent_id
                    INNER JOIN tenants tenant
                        ON tenant.id = agent.tenant_id
                    WHERE kb.public_id = :knowledgeBasePublicId
                      AND tenant.public_id = :tenantPublicId
                      AND kb.is_deleted = 0
                      AND kb.is_active = 1
                      AND chunk.is_deleted = 0
                      AND chunk.is_active = 1
                      AND MATCH(chunk.chunk_content)
                          AGAINST (:searchQuery IN NATURAL LANGUAGE MODE)
                    ORDER BY MATCH(chunk.chunk_content)
                        AGAINST (:searchQuery IN NATURAL LANGUAGE MODE) DESC
                    LIMIT :limitValue
                    """,
            nativeQuery = true
    )
    List<KnowledgeBaseChunk> searchByKnowledgeBase(
            @Param("knowledgeBasePublicId") String knowledgeBasePublicId,
            @Param("tenantPublicId") String tenantPublicId,
            @Param("searchQuery") String searchQuery,
            @Param("limitValue") int limitValue
    );
}