package com.infinitio.aivoiceplatform.knowledgebase.controller;

import com.infi.library.annotation.RequiresPermission;
import com.infinitio.aivoiceplatform.common.dto.ApiResponse;
import com.infinitio.aivoiceplatform.common.util.ResponseBuilder;
import com.infinitio.aivoiceplatform.knowledgebase.dto.request.CreateKnowledgeBaseFaqRequest;
import com.infinitio.aivoiceplatform.knowledgebase.dto.response.KnowledgeBaseSourceResponse;
import com.infinitio.aivoiceplatform.knowledgebase.service.KnowledgeIngestionService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/knowledge-base-sources")
@Tag(
        name = "Knowledge Base Sources",
        description = "FAQ and document ingestion APIs"
)
public class KnowledgeBaseSourceController {

    private final KnowledgeIngestionService ingestionService;

    @Operation(summary = "Add FAQ to Knowledge Base")
    @RequiresPermission("KNOWLEDGEBASE_UPDATE")
    @PostMapping("/faq")
    public ResponseEntity<ApiResponse<KnowledgeBaseSourceResponse>> addFaq(
            @Valid @RequestBody CreateKnowledgeBaseFaqRequest request) {

        KnowledgeBaseSourceResponse response =
                ingestionService.addFaq(request);

        return ResponseBuilder.created(
                response,
                "FAQ added to knowledge base successfully."
        );
    }

    @Operation(summary = "Upload document to Knowledge Base")
    @RequiresPermission("KNOWLEDGEBASE_UPDATE")
    @PostMapping(
            value = "/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<ApiResponse<KnowledgeBaseSourceResponse>> upload(
            @RequestParam("knowledgeBasePublicId")
            String knowledgeBasePublicId,

            @RequestPart("file")
            MultipartFile file) {

        log.info(
                "Knowledge document upload requested. kbPublicId={}, filename={}",
                knowledgeBasePublicId,
                file == null ? null : file.getOriginalFilename()
        );

        KnowledgeBaseSourceResponse response =
                ingestionService.uploadDocument(
                        knowledgeBasePublicId,
                        file
                );

        return ResponseBuilder.created(
                response,
                "Document uploaded and indexed successfully."
        );
    }
}