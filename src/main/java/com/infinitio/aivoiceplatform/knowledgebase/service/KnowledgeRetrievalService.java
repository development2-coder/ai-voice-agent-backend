package com.infinitio.aivoiceplatform.knowledgebase.service;

import java.util.List;

public interface KnowledgeRetrievalService {

    List<String> search(
            String knowledgeBasePublicId,
            String tenantPublicId,
            String query,
            int topK
    );
}