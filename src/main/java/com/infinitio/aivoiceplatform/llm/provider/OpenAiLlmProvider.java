
package com.infinitio.aivoiceplatform.llm.provider;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import tools.jackson.databind.JsonNode;

import com.infinitio.aivoiceplatform.aiprovider.config.AiProviderProperties;
import com.infinitio.aivoiceplatform.llm.dto.runtime.LlmGenerationRequestDto;
import com.infinitio.aivoiceplatform.llm.dto.runtime.LlmGenerationResponseDto;
import com.infinitio.aivoiceplatform.llm.dto.runtime.LlmMessageDto;

import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

@Slf4j
@Component
public class OpenAiLlmProvider implements LlmProvider {

    private static final String PROVIDER_CODE = "OPENAI";

    private static final String DEFAULT_BASE_URL =
            "https://api.openai.com/v1";

    private final WebClient webClient;
    private final AiProviderProperties properties;

    public OpenAiLlmProvider(AiProviderProperties properties) {

        this.properties = properties;

        String baseUrl = properties.getOpenai().getBaseUrl();

        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = DEFAULT_BASE_URL;
        }

        this.webClient = WebClient.builder()
                .baseUrl(baseUrl.replaceAll("/+$", ""))
                .defaultHeader(
                        HttpHeaders.CONTENT_TYPE,
                        MediaType.APPLICATION_JSON_VALUE
                )
                .build();
    }

    @Override
    public String getProviderCode() {
        return PROVIDER_CODE;
    }

    @Override
    public boolean isAvailable() {

        var config = properties.getOpenai();

        return config.getApiKey() != null
                && !config.getApiKey().isBlank()
                && config.getResponseTimeout() != null
                && config.getResponseTimeout() > 0;
    }

    @Override
    public LlmGenerationResponseDto generate(
            LlmGenerationRequestDto request) {

        validateRequest(request);

        var config = properties.getOpenai();

        String apiKey = config.getApiKey();

        String model = request.getModel();

        if (model == null || model.isBlank()) {
            model = config.getDefaultModel();
        }

        if (model == null || model.isBlank()) {
            throw new IllegalStateException(
                    "OpenAI model is not configured."
            );
        }

        long startTime = System.currentTimeMillis();

        Map<String, Object> payload = new LinkedHashMap<>();

        payload.put("model", model);

        payload.put(
                "messages",
                request.getMessages()
                        .stream()
                        .map(this::toMessage)
                        .toList()
        );

        if (request.getTemperature() != null) {
            payload.put(
                    "temperature",
                    request.getTemperature()
            );
        }

        if (request.getMaxTokens() != null) {
            payload.put(
                    "max_completion_tokens",
                    request.getMaxTokens()
            );
        }

        log.info(
                "Starting OpenAI LLM generation. callId={}, model={}, messages={}",
                request.getCallId(),
                model,
                request.getMessages().size()
        );

        try {

            JsonNode response = webClient.post()
                    .uri("/chat/completions")
                    .header(
                            HttpHeaders.AUTHORIZATION,
                            "Bearer " + apiKey
                    )
                    .bodyValue(payload)
                    .retrieve()
                    .bodyToMono(JsonNode.class)
                    .block(resolveTimeout());

            if (response == null) {
                throw new IllegalStateException(
                        "OpenAI returned an empty response."
                );
            }

            JsonNode choices = response.path("choices");

            if (!choices.isArray() || choices.isEmpty()) {
                throw new IllegalStateException(
                        "OpenAI response does not contain choices."
                );
            }

            JsonNode message = choices.get(0).path("message");

            String content = message.path("content").asText(null);

            if (content == null || content.isBlank()) {
                throw new IllegalStateException(
                        "OpenAI returned empty assistant content."
                );
            }

            JsonNode usage = response.path("usage");

            long latency = System.currentTimeMillis() - startTime;

            LlmGenerationResponseDto result =
                    LlmGenerationResponseDto.builder()
                            .callId(request.getCallId())
                            .content(content)
                            .language(request.getLanguage())
                            .provider(PROVIDER_CODE)
                            .model(response.path("model").asText(model))
                            .finalResponse(request.isFinalResponse())
                            .latencyMs(latency)
                            .inputTokens(readLong(usage, "prompt_tokens"))
                            .outputTokens(readLong(usage, "completion_tokens"))
                            .totalTokens(readLong(usage, "total_tokens"))
                            .providerRequestId(
                                    response.path("id").asText(null)
                            )
                            .build();

            log.info(
                    "OpenAI generation completed. callId={}, model={}, latencyMs={}, inputTokens={}, outputTokens={}",
                    request.getCallId(),
                    result.getModel(),
                    latency,
                    result.getInputTokens(),
                    result.getOutputTokens()
            );

            return result;

        } catch (WebClientResponseException exception) {

            log.error(
                    "OpenAI API error. callId={}, status={}, response={}",
                    request.getCallId(),
                    exception.getStatusCode(),
                    exception.getResponseBodyAsString()
            );

            throw new IllegalStateException(
                    "OpenAI API request failed. HTTP status: "
                            + exception.getStatusCode(),
                    exception
            );

        } catch (Exception exception) {

            log.error(
                    "OpenAI LLM failed. callId={}, model={}, errorType={}",
                    request.getCallId(),
                    model,
                    exception.getClass().getSimpleName(),
                    exception
            );

            throw new IllegalStateException(
                    "OpenAI LLM generation failed.",
                    exception
            );
        }
    }

    private Map<String, Object> toMessage(LlmMessageDto message) {

        Map<String, Object> result = new LinkedHashMap<>();

        result.put("role", message.getRole());
        result.put("content", message.getContent());

        return result;
    }

    private Long readLong(JsonNode node, String field) {

        JsonNode value = node.path(field);

        return value.isNumber() ? value.asLong() : null;
    }

    private Duration resolveTimeout() {

        Integer timeout =
                properties.getOpenai().getResponseTimeout();

        if (timeout == null || timeout <= 0) {
            throw new IllegalStateException(
                    "OPENAI_RESPONSE_TIMEOUT is not configured."
            );
        }

        return Duration.ofSeconds(timeout);
    }

    private void validateRequest(LlmGenerationRequestDto request) {

        if (request == null) {
            throw new IllegalArgumentException(
                    "LLM request is required."
            );
        }

        if (request.getCallId() == null
                || request.getCallId().isBlank()) {
            throw new IllegalArgumentException(
                    "Call ID is required."
            );
        }

        if (request.getMessages() == null
                || request.getMessages().isEmpty()) {
            throw new IllegalArgumentException(
                    "At least one conversation message is required."
            );
        }

        if (request.getMessages().stream().anyMatch(
                message -> message == null
                        || message.getRole() == null
                        || message.getRole().isBlank()
                        || message.getContent() == null
                        || message.getContent().isBlank()
        )) {
            throw new IllegalArgumentException(
                    "Every message must contain a role and content."
            );
        }
    }
}
