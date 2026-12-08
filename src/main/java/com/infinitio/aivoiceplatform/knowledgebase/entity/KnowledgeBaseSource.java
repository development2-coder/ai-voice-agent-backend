package com.infinitio.aivoiceplatform.knowledgebase.entity;

import com.infinitio.aivoiceplatform.common.entity.BaseEntity;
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
        name = "knowledge_base_sources",
        indexes = {
                @Index(
                        name = "idx_kb_source_parent",
                        columnList = "knowledge_base_id,is_deleted,is_active"
                )
        }
)
public class KnowledgeBaseSource extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "knowledge_base_id", nullable = false)
    private KnowledgeBase knowledgeBase;

    @Column(name = "source_type", nullable = false, length = 20)
    private String sourceType;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "faq_question", columnDefinition = "TEXT")
    private String faqQuestion;

    @Column(name = "source_url", length = 1500)
    private String sourceUrl;

    @Column(name = "file_name", length = 255)
    private String fileName;

    @Column(name = "file_path", length = 1500)
    private String filePath;

    @Column(name = "mime_type", length = 150)
    private String mimeType;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(name = "extracted_content", columnDefinition = "LONGTEXT")
    private String extractedContent;

    @Column(name = "processing_status", nullable = false, length = 30)
    private String processingStatus;

    @Column(name = "processing_error", columnDefinition = "TEXT")
    private String processingError;

    @PrePersist
    public void initializeStatus() {
        if (processingStatus == null || processingStatus.isBlank()) {
            processingStatus = "PENDING";
        }
    }
}