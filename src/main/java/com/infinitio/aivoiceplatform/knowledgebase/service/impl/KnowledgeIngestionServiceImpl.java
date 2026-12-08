package com.infinitio.aivoiceplatform.knowledgebase.service.impl;

import com.infinitio.aivoiceplatform.auth.service.TenantAccessService;
import com.infinitio.aivoiceplatform.knowledgebase.dto.request.CreateKnowledgeBaseFaqRequest;
import com.infinitio.aivoiceplatform.knowledgebase.dto.response.KnowledgeBaseSourceResponse;
import com.infinitio.aivoiceplatform.knowledgebase.entity.KnowledgeBase;
import com.infinitio.aivoiceplatform.knowledgebase.entity.KnowledgeBaseSource;
import com.infinitio.aivoiceplatform.knowledgebase.repository.KnowledgeBaseRepository;
import com.infinitio.aivoiceplatform.knowledgebase.repository.KnowledgeBaseSourceRepository;
import com.infinitio.aivoiceplatform.knowledgebase.service.KnowledgeIngestionService;
import com.infinitio.aivoiceplatform.knowledgebase.validator.KnowledgeBaseValidator;
import com.infinitio.aivoiceplatform.knowledgebasechunk.entity.KnowledgeBaseChunk;
import com.infinitio.aivoiceplatform.knowledgebasechunk.repository.KnowledgeBaseChunkRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class KnowledgeIngestionServiceImpl
        implements KnowledgeIngestionService {

    private static final int NOT_DELETED = 0;
    private static final int CHUNK_SIZE = 1200;
    private static final int CHUNK_OVERLAP = 150;
    private static final long MAX_FILE_SIZE = 10 * 1024 * 1024;

    private final KnowledgeBaseValidator knowledgeBaseValidator;
    private final KnowledgeBaseSourceRepository sourceRepository;
    private final KnowledgeBaseChunkRepository chunkRepository;
    private final TenantAccessService tenantAccessService;

    @Value("${app.knowledge-base.storage-path:uploads/knowledge-base}")
    private String storagePath;

    private final Tika tika = new Tika();

    @Override
    public KnowledgeBaseSourceResponse addFaq(
            CreateKnowledgeBaseFaqRequest request) {

        KnowledgeBase knowledgeBase =
                knowledgeBaseValidator.validateAndGet(
                        request.getKnowledgeBasePublicId()
                );

        tenantAccessService.validateKnowledgeBaseAccess(knowledgeBase);

        String content = """
                Question: %s

                Answer: %s
                """.formatted(
                request.getQuestion().trim(),
                request.getAnswer().trim()
        );

        KnowledgeBaseSource source = KnowledgeBaseSource.builder()
                .knowledgeBase(knowledgeBase)
                .sourceType("FAQ")
                .title(request.getTitle().trim())
                .faqQuestion(request.getQuestion().trim())
                .extractedContent(content)
                .processingStatus("COMPLETED")
                .createdBy(tenantAccessService.getCurrentUserId())
                .build();

        KnowledgeBaseSource saved = sourceRepository.saveAndFlush(source);

        saveChunks(knowledgeBase, saved, content);

        return toResponse(saved);
    }

    @Override
    public KnowledgeBaseSourceResponse uploadDocument(
            String knowledgeBasePublicId,
            MultipartFile file) {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(
                    "Please select a document to upload."
            );
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException(
                    "Maximum document size is 10 MB."
            );
        }

        KnowledgeBase knowledgeBase =
                knowledgeBaseValidator.validateAndGet(
                        knowledgeBasePublicId
                );

        tenantAccessService.validateKnowledgeBaseAccess(knowledgeBase);

        String originalName = file.getOriginalFilename();

        if (originalName == null || originalName.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid document filename."
            );
        }

        String extension = getExtension(originalName);

        if (!List.of("pdf", "docx", "txt", "csv", "xlsx", "xls")
                .contains(extension)) {
            throw new IllegalArgumentException(
                    "Supported formats: PDF, DOCX, TXT, CSV, XLSX and XLS."
            );
        }

        try {
            Path directory = Paths.get(storagePath)
                    .toAbsolutePath()
                    .normalize();

            Files.createDirectories(directory);

            String storedName = UUID.randomUUID() + "." + extension;
            Path destination = directory.resolve(storedName).normalize();

            if (!destination.startsWith(directory)) {
                throw new IllegalArgumentException(
                        "Invalid document path."
                );
            }

            try (InputStream input = file.getInputStream()) {
                Files.copy(input, destination);
            }

            String extractedText;

            try (InputStream input = Files.newInputStream(destination)) {
                extractedText = tika.parseToString(input);
            }

            if (extractedText == null || extractedText.isBlank()) {
                Files.deleteIfExists(destination);

                throw new IllegalArgumentException(
                        "No readable text was found in the uploaded document."
                );
            }

            KnowledgeBaseSource source = KnowledgeBaseSource.builder()
                    .knowledgeBase(knowledgeBase)
                    .sourceType("FILE")
                    .title(originalName)
                    .fileName(originalName)
                    .filePath(destination.toString())
                    .mimeType(file.getContentType())
                    .fileSize(file.getSize())
                    .extractedContent(extractedText)
                    .processingStatus("COMPLETED")
                    .createdBy(tenantAccessService.getCurrentUserId())
                    .build();

            KnowledgeBaseSource saved =
                    sourceRepository.saveAndFlush(source);

            saveChunks(knowledgeBase, saved, extractedText);

            log.info(
                    "Knowledge document ingested. sourcePublicId={}, kbPublicId={}",
                    saved.getPublicId(),
                    knowledgeBase.getPublicId()
            );

            return toResponse(saved);

        } catch (IllegalArgumentException exception) {
            throw exception;

        } catch (Exception exception) {
            log.error(
                    "Knowledge document ingestion failed. kbPublicId={}",
                    knowledgeBasePublicId,
                    exception
            );

            throw new IllegalStateException(
                    "Unable to process the uploaded document.",
                    exception
            );
        }
    }

    private void saveChunks(
            KnowledgeBase knowledgeBase,
            KnowledgeBaseSource source,
            String content) {

        List<String> chunks = splitIntoChunks(content);

        List<KnowledgeBaseChunk> entities = new ArrayList<>();

        for (int i = 0; i < chunks.size(); i++) {

            entities.add(
                    KnowledgeBaseChunk.builder()
                            .source(source)
                            .knowledgeBase(knowledgeBase)
                            .chunkIndex(i)
                            .chunkContent(chunks.get(i))
                            .createdBy(tenantAccessService.getCurrentUserId())
                            .build()
            );
        }

        chunkRepository.saveAll(entities);
    }

    private List<String> splitIntoChunks(String content) {

        List<String> chunks = new ArrayList<>();

        String normalized = content
                .replaceAll("\\s+", " ")
                .trim();

        int start = 0;

        while (start < normalized.length()) {

            int end = Math.min(
                    start + CHUNK_SIZE,
                    normalized.length()
            );

            if (end < normalized.length()) {
                int boundary = normalized.lastIndexOf(' ', end);

                if (boundary > start + (CHUNK_SIZE / 2)) {
                    end = boundary;
                }
            }

            String chunk = normalized.substring(start, end).trim();

            if (!chunk.isBlank()) {
                chunks.add(chunk);
            }

            if (end >= normalized.length()) {
                break;
            }

            start = Math.max(0, end - CHUNK_OVERLAP);
        }

        return chunks;
    }

    private String getExtension(String filename) {

        int index = filename.lastIndexOf('.');

        if (index < 0 || index == filename.length() - 1) {
            return "";
        }

        return filename.substring(index + 1)
                .toLowerCase(Locale.ROOT);
    }

    private KnowledgeBaseSourceResponse toResponse(
            KnowledgeBaseSource source) {

        return KnowledgeBaseSourceResponse.builder()
                .publicId(source.getPublicId())
                .knowledgeBasePublicId(
                        source.getKnowledgeBase().getPublicId()
                )
                .sourceType(source.getSourceType())
                .title(source.getTitle())
                .question(source.getFaqQuestion())
                .sourceUrl(source.getSourceUrl())
                .fileName(source.getFileName())
                .processingStatus(source.getProcessingStatus())
                .processingError(source.getProcessingError())
                .createdAt(source.getCreatedAt())
                .build();
    }
}