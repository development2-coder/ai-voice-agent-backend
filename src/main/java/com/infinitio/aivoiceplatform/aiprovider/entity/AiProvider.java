
package com.infinitio.aivoiceplatform.aiprovider.entity;

import com.infinitio.aivoiceplatform.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.*;
import lombok.experimental.SuperBuilder;

@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "ai_providers",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_ai_providers_code",
                        columnNames = "provider_code"
                )
        }
)
public class AiProvider extends BaseEntity {

    @Column(name = "provider_code", nullable = false, length = 50)
    private String providerCode;

    @Column(name = "provider_name", nullable = false, length = 100)
    private String providerName;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "base_url", length = 500)
    private String baseUrl;
}
