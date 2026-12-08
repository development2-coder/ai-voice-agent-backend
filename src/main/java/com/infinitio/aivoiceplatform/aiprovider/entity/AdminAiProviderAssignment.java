
package com.infinitio.aivoiceplatform.aiprovider.entity;

import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import com.infinitio.aivoiceplatform.common.entity.BaseEntity;
import com.infinitio.aivoiceplatform.user.entity.User;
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
        name = "admin_ai_provider_assignments",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_admin_provider_assignment",
                        columnNames = {
                                "admin_id", "provider_id", "service_type"
                        }
                )
        }
)
public class AdminAiProviderAssignment extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admin_id", nullable = false)
    private User admin;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "provider_id", nullable = false)
    private AiProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(name = "service_type", nullable = false, length = 30)
    private AiServiceType serviceType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "model_id")
    private AiProviderModel model;

    @Column(name = "is_default", nullable = false)
    private Boolean isDefault;
}
