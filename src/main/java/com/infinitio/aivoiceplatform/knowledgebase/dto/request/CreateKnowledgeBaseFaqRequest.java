package com.infinitio.aivoiceplatform.knowledgebase.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateKnowledgeBaseFaqRequest {

    @NotBlank
    private String knowledgeBasePublicId;

    @NotBlank
    @Size(max = 255)
    private String title;

    @NotBlank
    private String question;

    @NotBlank
    private String answer;
}