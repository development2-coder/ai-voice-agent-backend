package com.infinitio.aivoiceplatform.knowledgebase.service.impl;

import com.infinitio.aivoiceplatform.knowledgebasechunk.entity.KnowledgeBaseChunk;
import com.infinitio.aivoiceplatform.knowledgebasechunk.repository.KnowledgeBaseChunkRepository;
import com.infinitio.aivoiceplatform.knowledgebase.service.KnowledgeRetrievalService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeRetrievalServiceImpl
        implements KnowledgeRetrievalService {

    private static final int DEFAULT_TOP_K = 5;
    private static final int MAX_TOP_K = 10;

    private final KnowledgeBaseChunkRepository chunkRepository;

    @Override
    @Transactional(readOnly = true)
    public List<String> search(
            String knowledgeBasePublicId,
            String tenantPublicId,
            String query,
            int topK) {

        if (knowledgeBasePublicId == null
                || knowledgeBasePublicId.isBlank()) {
            throw new IllegalArgumentException(
                    "Knowledge Base public ID is required."
            );
        }

        if (tenantPublicId == null || tenantPublicId.isBlank()) {
            throw new IllegalArgumentException(
                    "Tenant public ID is required."
            );
        }

        if (query == null || query.isBlank()) {
            return List.of();
        }

        int limit = topK <= 0
                ? DEFAULT_TOP_K
                : Math.min(topK, MAX_TOP_K);

        List<KnowledgeBaseChunk> results =
                chunkRepository.searchByKnowledgeBase(
                        knowledgeBasePublicId,
                        tenantPublicId,
                        query.trim(),
                        limit
                );

        return results.stream()
                .map(KnowledgeBaseChunk::getChunkContent)
                .filter(content ->
                        content != null && !content.isBlank()
                )
                .toList();
    }
}