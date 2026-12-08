
package com.infinitio.aivoiceplatform.aiprovider.dto.request;

import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * Request DTO for adding a model to an AI provider.
 *
 * Examples:
 * Sarvam LLM: sarvam-105b-conversations
 * Sarvam STT: saaras:v4
 * ElevenLabs TTS: eleven_multilingual_v2
 *
 * Model availability and streaming support must be
 * verified against the actual provider API.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateAiProviderModelRequest {

    @NotNull(message = "Service type is required.")
    private AiServiceType serviceType;

    @NotBlank(message = "Model code is required.")
    @Size(max = 150, message = "Model code cannot exceed 150 characters.")
    private String modelCode;

    @NotBlank(message = "Model name is required.")
    @Size(max = 150, message = "Model name cannot exceed 150 characters.")
    private String modelName;

    @NotNull(message = "Streaming support must be specified.")
    private Boolean supportsStreaming;
}
