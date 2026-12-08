
package com.infinitio.aivoiceplatform.aiprovider.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateAiProviderModelRequest {

    @NotBlank(message = "Model code is required.")
    @Size(max = 150, message = "Model code cannot exceed 150 characters.")
    private String modelCode;

    @NotBlank(message = "Model name is required.")
    @Size(max = 150, message = "Model name cannot exceed 150 characters.")
    private String modelName;

    @NotNull(message = "Streaming support must be specified.")
    private Boolean supportsStreaming;
}
