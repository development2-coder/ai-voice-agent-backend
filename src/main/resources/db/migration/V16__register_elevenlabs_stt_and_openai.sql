
-- Register OpenAI provider if it does not exist.

INSERT INTO ai_providers (
    public_id,
    provider_code,
    provider_name,
    description,
    is_active,
    is_deleted,
    created_by
)
SELECT
    UUID(),
    'OPENAI',
    'OpenAI',
    'OpenAI LLM provider',
    1,
    0,
    0
    WHERE NOT EXISTS (
    SELECT 1
    FROM ai_providers
    WHERE provider_code = 'OPENAI'
      AND is_deleted = 0
);

-- Register ElevenLabs STT capability.

INSERT INTO ai_provider_capabilities (
    public_id,
    provider_id,
    service_type,
    is_active,
    is_deleted,
    created_by
)
SELECT
    UUID(),
    p.id,
    'STT',
    1,
    0,
    0
FROM ai_providers p
WHERE p.provider_code = 'ELEVENLABS'
  AND p.is_deleted = 0
  AND NOT EXISTS (
    SELECT 1
    FROM ai_provider_capabilities c
    WHERE c.provider_id = p.id
      AND c.service_type = 'STT'
      AND c.is_deleted = 0
);

-- Register OpenAI LLM capability.

INSERT INTO ai_provider_capabilities (
    public_id,
    provider_id,
    service_type,
    is_active,
    is_deleted,
    created_by
)
SELECT
    UUID(),
    p.id,
    'LLM',
    1,
    0,
    0
FROM ai_providers p
WHERE p.provider_code = 'OPENAI'
  AND p.is_deleted = 0
  AND NOT EXISTS (
    SELECT 1
    FROM ai_provider_capabilities c
    WHERE c.provider_id = p.id
      AND c.service_type = 'LLM'
      AND c.is_deleted = 0
);
