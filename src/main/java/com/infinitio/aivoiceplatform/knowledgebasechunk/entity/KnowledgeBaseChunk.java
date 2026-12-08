package com.infinitio.aivoiceplatform.knowledgebasechunk.entity;

import com.infinitio.aivoiceplatform.common.entity.BaseEntity;
import com.infinitio.aivoiceplatform.knowledgebase.entity.KnowledgeBase;
import com.infinitio.aivoiceplatform.knowledgebase.entity.KnowledgeBaseSource;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
@Entity
@Table(
        name = "knowledge_base_chunks",
        indexes = {
                @Index(
                        name = "idx_kb_chunk_source",
                        columnList = "source_id,is_deleted,is_active"
                ),
                @Index(
                        name = "idx_kb_chunk_parent",
                        columnList = "knowledge_base_id,is_deleted,is_active"
                )
        }
)
public class KnowledgeBaseChunk extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_id", nullable = false)
    private KnowledgeBaseSource source;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "knowledge_base_id", nullable = false)
    private KnowledgeBase knowledgeBase;

    @Column(name = "chunk_index", nullable = false)
    private Integer chunkIndex;

    @Column(name = "chunk_content", nullable = false, columnDefinition = "LONGTEXT")
    private String chunkContent;
}