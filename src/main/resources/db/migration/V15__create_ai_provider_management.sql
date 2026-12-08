
-- =========================================================
-- AI PROVIDERS
-- =========================================================

CREATE TABLE ai_providers (
                              id BIGINT NOT NULL AUTO_INCREMENT,
                              public_id VARCHAR(36) NOT NULL,
                              provider_code VARCHAR(50) NOT NULL,
                              provider_name VARCHAR(100) NOT NULL,
                              description VARCHAR(500),
                              base_url VARCHAR(500),

                              is_active INT NOT NULL DEFAULT 1,
                              is_deleted INT NOT NULL DEFAULT 0,

                              created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                              created_by BIGINT NOT NULL,
                              updated_at DATETIME NULL,
                              updated_by BIGINT NULL,
                              deleted_at DATETIME NULL,

                              PRIMARY KEY (id),
                              UNIQUE KEY uk_ai_providers_public_id (public_id),
                              UNIQUE KEY uk_ai_providers_code (provider_code)
);

-- =========================================================
-- PROVIDER CAPABILITIES
-- =========================================================

CREATE TABLE ai_provider_capabilities (
                                          id BIGINT NOT NULL AUTO_INCREMENT,
                                          public_id VARCHAR(36) NOT NULL,
                                          provider_id BIGINT NOT NULL,
                                          service_type VARCHAR(30) NOT NULL,

                                          is_active INT NOT NULL DEFAULT 1,
                                          is_deleted INT NOT NULL DEFAULT 0,

                                          created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                          created_by BIGINT NOT NULL,
                                          updated_at DATETIME NULL,
                                          updated_by BIGINT NULL,
                                          deleted_at DATETIME NULL,

                                          PRIMARY KEY (id),
                                          UNIQUE KEY uk_ai_provider_capability_public_id (public_id),
                                          UNIQUE KEY uk_ai_provider_capability (provider_id, service_type),

                                          CONSTRAINT fk_ai_provider_capability_provider
                                              FOREIGN KEY (provider_id) REFERENCES ai_providers(id)
);

-- =========================================================
-- PROVIDER MODELS
-- =========================================================

CREATE TABLE ai_provider_models (
                                    id BIGINT NOT NULL AUTO_INCREMENT,
                                    public_id VARCHAR(36) NOT NULL,
                                    provider_id BIGINT NOT NULL,
                                    service_type VARCHAR(30) NOT NULL,
                                    model_code VARCHAR(150) NOT NULL,
                                    model_name VARCHAR(150) NOT NULL,
                                    supports_streaming TINYINT(1) NOT NULL DEFAULT 0,

                                    is_active INT NOT NULL DEFAULT 1,
                                    is_deleted INT NOT NULL DEFAULT 0,

                                    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                    created_by BIGINT NOT NULL,
                                    updated_at DATETIME NULL,
                                    updated_by BIGINT NULL,
                                    deleted_at DATETIME NULL,

                                    PRIMARY KEY (id),
                                    UNIQUE KEY uk_ai_provider_model_public_id (public_id),
                                    UNIQUE KEY uk_ai_provider_model (
                                        provider_id, service_type, model_code
                                        ),

                                    CONSTRAINT fk_ai_provider_model_provider
                                        FOREIGN KEY (provider_id) REFERENCES ai_providers(id)
);

-- =========================================================
-- PROVIDER CREDENTIALS
-- Store encrypted credentials only.
-- Never store plaintext API keys.
-- =========================================================

CREATE TABLE ai_provider_credentials (
                                         id BIGINT NOT NULL AUTO_INCREMENT,
                                         public_id VARCHAR(36) NOT NULL,
                                         provider_id BIGINT NOT NULL,
                                         credential_ciphertext LONGTEXT NOT NULL,
                                         encryption_key_version VARCHAR(50) NOT NULL,

                                         is_active INT NOT NULL DEFAULT 1,
                                         is_deleted INT NOT NULL DEFAULT 0,

                                         created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                         created_by BIGINT NOT NULL,
                                         updated_at DATETIME NULL,
                                         updated_by BIGINT NULL,
                                         deleted_at DATETIME NULL,

                                         PRIMARY KEY (id),
                                         UNIQUE KEY uk_ai_provider_credential_public_id (public_id),
                                         UNIQUE KEY uk_ai_provider_credential_provider (provider_id),

                                         CONSTRAINT fk_ai_provider_credential_provider
                                             FOREIGN KEY (provider_id) REFERENCES ai_providers(id)
);

-- =========================================================
-- ADMIN PROVIDER ASSIGNMENTS
-- =========================================================

CREATE TABLE admin_ai_provider_assignments (
                                               id BIGINT NOT NULL AUTO_INCREMENT,
                                               public_id VARCHAR(36) NOT NULL,
                                               admin_id BIGINT NOT NULL,
                                               provider_id BIGINT NOT NULL,
                                               service_type VARCHAR(30) NOT NULL,
                                               model_id BIGINT NULL,
                                               is_default TINYINT(1) NOT NULL DEFAULT 1,

                                               is_active INT NOT NULL DEFAULT 1,
                                               is_deleted INT NOT NULL DEFAULT 0,

                                               created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                               created_by BIGINT NOT NULL,
                                               updated_at DATETIME NULL,
                                               updated_by BIGINT NULL,
                                               deleted_at DATETIME NULL,

                                               PRIMARY KEY (id),
                                               UNIQUE KEY uk_admin_provider_assignment_public_id (public_id),
                                               UNIQUE KEY uk_admin_provider_assignment (
                                                   admin_id, provider_id, service_type
                                                   ),

                                               INDEX idx_admin_provider_assignment_admin (admin_id),
                                               INDEX idx_admin_provider_assignment_provider (provider_id),

                                               CONSTRAINT fk_admin_provider_assignment_admin
                                                   FOREIGN KEY (admin_id) REFERENCES users(id),

                                               CONSTRAINT fk_admin_provider_assignment_provider
                                                   FOREIGN KEY (provider_id) REFERENCES ai_providers(id),

                                               CONSTRAINT fk_admin_provider_assignment_model
                                                   FOREIGN KEY (model_id) REFERENCES ai_provider_models(id)
);

-- =========================================================
-- INITIAL PROVIDER MASTER DATA
-- =========================================================

INSERT INTO ai_providers (
    public_id,
    provider_code,
    provider_name,
    description,
    is_active,
    is_deleted,
    created_by
)
VALUES
    (
        UUID(),
        'SARVAM',
        'Sarvam AI',
        'Sarvam AI provider',
        1,
        0,
        0
    ),
    (
        UUID(),
        'ELEVENLABS',
        'ElevenLabs',
        'ElevenLabs AI provider',
        1,
        0,
        0
    );

-- Sarvam capabilities currently used by the application.

INSERT INTO ai_provider_capabilities (
    public_id, provider_id, service_type,
    is_active, is_deleted, created_by
)
SELECT UUID(), id, 'LLM', 1, 0, 0
FROM ai_providers WHERE provider_code = 'SARVAM';

INSERT INTO ai_provider_capabilities (
    public_id, provider_id, service_type,
    is_active, is_deleted, created_by
)
SELECT UUID(), id, 'STT', 1, 0, 0
FROM ai_providers WHERE provider_code = 'SARVAM';

INSERT INTO ai_provider_capabilities (
    public_id, provider_id, service_type,
    is_active, is_deleted, created_by
)
SELECT UUID(), id, 'TTS', 1, 0, 0
FROM ai_providers WHERE provider_code = 'SARVAM';

-- ElevenLabs TTS capability for the initial integration.

INSERT INTO ai_provider_capabilities (
    public_id, provider_id, service_type,
    is_active, is_deleted, created_by
)
SELECT UUID(), id, 'TTS', 1, 0, 0
FROM ai_providers WHERE provider_code = 'ELEVENLABS';
