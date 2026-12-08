package com.infinitio.aivoiceplatform.knowledgebase.service;

import com.infinitio.aivoiceplatform.knowledgebase.dto.request.CreateKnowledgeBaseFaqRequest;
import com.infinitio.aivoiceplatform.knowledgebase.dto.response.KnowledgeBaseSourceResponse;
import org.springframework.web.multipart.MultipartFile;

public interface KnowledgeIngestionService {

    KnowledgeBaseSourceResponse addFaq(
            CreateKnowledgeBaseFaqRequest request
    );

    KnowledgeBaseSourceResponse uploadDocument(
            String knowledgeBasePublicId,
            MultipartFile file
    );
}