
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
        name = "ai_provider_capabilities",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_ai_provider_capability",
                        columnNames = {"provider_id", "service_type"}
                )
        }
)
public class AiProviderCapability extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "provider_id", nullable = false)
    private AiProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(name = "service_type", nullable = false, length = 30)
    private AiServiceType serviceType;
}
