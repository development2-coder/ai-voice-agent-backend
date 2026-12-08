
package com.infinitio.aivoiceplatform.aiprovider.entity;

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
@Table(name = "ai_provider_credentials")
public class AiProviderCredential extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "provider_id",
            nullable = false,
            unique = true
    )
    private AiProvider provider;

    @Lob
    @Column(
            name = "credential_ciphertext",
            nullable = false,
            columnDefinition = "LONGTEXT"
    )
    private String credentialCiphertext;

    @Column(
            name = "encryption_key_version",
            nullable = false,
            length = 50
    )
    private String encryptionKeyVersion;
}
