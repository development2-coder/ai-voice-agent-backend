package com.infinitio.aivoiceplatform.complaint.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.callsession.dto.CallConversationMessageDto;
import com.infinitio.aivoiceplatform.complaint.service.ComplaintExtractionService;
import com.infinitio.aivoiceplatform.llm.config.LlmProperties;
import com.infinitio.aivoiceplatform.llm.dto.runtime.LlmGenerationRequestDto;
import com.infinitio.aivoiceplatform.llm.dto.runtime.LlmGenerationResponseDto;
import com.infinitio.aivoiceplatform.llm.dto.runtime.LlmMessageDto;
import com.infinitio.aivoiceplatform.llm.service.LlmRuntimeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ComplaintExtractionServiceImpl
        implements ComplaintExtractionService {

    private final LlmRuntimeService llmRuntimeService;
    private final LlmProperties llmProperties;
    private final ObjectMapper objectMapper;

    @Override
    public ExtractedComplaintDetails extract(
            String callId,
            List<CallConversationMessageDto> transcript) {

        if (transcript == null || transcript.isEmpty()) {
            log.info(
                    "Complaint extraction skipped because transcript is empty. callId={}",
                    callId
            );
            return emptyResult();
        }

        try {
            String transcriptText = buildTranscript(transcript);

            if (transcriptText.isBlank()) {
                return emptyResult();
            }

            String language = resolveLanguage();

            String systemPrompt = """
                    You are a structured complaint information extraction engine.

                    Analyze the provided customer support call transcript.

                    Extract only information that is explicitly supported by
                    the conversation. Never invent customer details.

                    Return ONLY valid JSON. Do not include Markdown,
                    explanations, or code fences.

                    Use this exact JSON structure:

                    {
                      "customerName": null,
                      "customerMobile": null,
                      "subject": null,
                      "description": null,
                      "conversationSummary": null,
                      "department": null,
                      "priority": "MEDIUM",
                      "customerInputs": {
                        "accountNumber": null,
                        "issueCategory": null,
                        "referenceNumber": null,
                        "preferredLanguage": null
                      }
                    }

                    Rules:
                    1. Use null when a value is not available.
                    2. Do not guess account numbers or mobile numbers.
                    3. Keep the subject short and meaningful.
                    4. Description should explain the customer's actual issue.
                    5. Summary should briefly describe the conversation.
                    6. Priority must be LOW, MEDIUM, HIGH, or URGENT.
                    7. Department should be a short department/category name
                       only when the transcript supports it.
                    8. Preserve customer-provided reference and account numbers.
                    9. Do not treat an AI-generated statement as a customer fact.
                    """;

            String userPrompt = """
                    Extract the complaint details from this call.

                    CALL ID: %s

                    TRANSCRIPT:
                    %s
                    """.formatted(callId, transcriptText);

            LlmGenerationRequestDto request =
                    LlmGenerationRequestDto.builder()
                            .callId(callId)
                            .language(language)
                            .finalResponse(true)
                            .messages(List.of(
                                    LlmMessageDto.builder()
                                            .role("system")
                                            .content(systemPrompt)
                                            .build(),
                                    LlmMessageDto.builder()
                                            .role("user")
                                            .content(userPrompt)
                                            .build()
                            ))
                            .build();

            LlmGenerationResponseDto response =
                    llmRuntimeService.generate(request);

            if (response == null
                    || response.getContent() == null
                    || response.getContent().isBlank()) {

                log.warn(
                        "Complaint extraction returned empty response. callId={}",
                        callId
                );

                return emptyResult();
            }

            return parseResponse(response.getContent(), callId);

        } catch (Exception exception) {

            /*
             * Extraction is supplementary.
             * A temporary LLM failure must not destroy the call's
             * already collected User Input details.
             */
            log.error(
                    "Complaint extraction failed. callId={}. " +
                            "Continuing with available complaint details.",
                    callId,
                    exception
            );

            return emptyResult();
        }
    }

    private String buildTranscript(
            List<CallConversationMessageDto> transcript) {

        StringBuilder builder = new StringBuilder();

        for (CallConversationMessageDto message : transcript) {

            if (message == null
                    || message.getText() == null
                    || message.getText().isBlank()) {
                continue;
            }

            String role = message.getRole() == null
                    ? "UNKNOWN"
                    : message.getRole().trim();

            builder.append(role)
                    .append(": ")
                    .append(message.getText().trim())
                    .append("\n");
        }

        return builder.toString();
    }

    private String resolveLanguage() {

        if (llmProperties.getSupportedLanguages() != null) {

            return llmProperties.getSupportedLanguages()
                    .stream()
                    .filter(value ->
                            value != null && !value.isBlank()
                    )
                    .findFirst()
                    .orElse("en-IN");
        }

        return "en-IN";
    }

    private ExtractedComplaintDetails parseResponse(
            String content,
            String callId) {

        try {
            String json = cleanJson(content);

            JsonNode root = objectMapper.readTree(json);

            Map<String, Object> customerInputs =
                    new LinkedHashMap<>();

            JsonNode inputNode = root.path("customerInputs");

            if (inputNode.isObject()) {
                inputNode.fields().forEachRemaining(entry -> {
                    JsonNode value = entry.getValue();

                    customerInputs.put(
                            entry.getKey(),
                            value.isNull()
                                    ? null
                                    : objectMapper.convertValue(
                                    value,
                                    Object.class
                            )
                    );
                });
            }

            return new ExtractedComplaintDetails(
                    textOrNull(root, "customerName"),
                    textOrNull(root, "customerMobile"),
                    textOrNull(root, "subject"),
                    textOrNull(root, "description"),
                    textOrNull(root, "conversationSummary"),
                    textOrNull(root, "department"),
                    textOrNull(root, "priority"),
                    customerInputs
            );

        } catch (Exception exception) {

            log.warn(
                    "Unable to parse complaint extraction JSON. callId={}, response={}",
                    callId,
                    content,
                    exception
            );

            return emptyResult();
        }
    }

    private String cleanJson(String content) {

        String value = content.trim();

        if (value.startsWith("```")) {
            value = value.replaceFirst("^```(?:json)?\\s*", "");
            value = value.replaceFirst("\\s*```$", "");
        }

        int firstBrace = value.indexOf('{');
        int lastBrace = value.lastIndexOf('}');

        if (firstBrace >= 0 && lastBrace > firstBrace) {
            value = value.substring(firstBrace, lastBrace + 1);
        }

        return value;
    }

    private String textOrNull(
            JsonNode node,
            String field) {

        JsonNode value = node.get(field);

        if (value == null || value.isNull()) {
            return null;
        }

        String text = value.asText();

        return text == null || text.isBlank()
                ? null
                : text.trim();
    }

    private ExtractedComplaintDetails emptyResult() {

        return new ExtractedComplaintDetails(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new LinkedHashMap<>()
        );
    }
}