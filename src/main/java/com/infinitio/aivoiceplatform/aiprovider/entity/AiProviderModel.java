
package com.infinitio.aivoiceplatform.aiprovider.entity;

import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import com.infinitio.aivoiceplatform.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "ai_provider_models",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_ai_provider_model",
                        columnNames = {
                                "provider_id", "service_type", "model_code"
                        }
                )
        }
)
public class AiProviderModel extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "provider_id", nullable = false)
    private AiProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(name = "service_type", nullable = false, length = 30)
    private AiServiceType serviceType;

    @Column(name = "model_code", nullable = false, length = 150)
    private String modelCode;

    @Column(name = "model_name", nullable = false, length = 150)
    private String modelName;

    @Column(name = "supports_streaming", nullable = false)
    private Boolean supportsStreaming;
}
