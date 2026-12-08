package com.infinitio.aivoiceplatform.knowledgebase.dto.response;

import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
public class KnowledgeBaseSourceResponse {

    private String publicId;
    private String knowledgeBasePublicId;
    private String sourceType;
    private String title;
    private String question;
    private String sourceUrl;
    private String fileName;
    private String processingStatus;
    private String processingError;
    private LocalDateTime createdAt;
}