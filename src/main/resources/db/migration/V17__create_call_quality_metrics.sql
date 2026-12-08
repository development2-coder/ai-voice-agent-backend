CREATE TABLE call_quality_metrics (

                                      id BIGINT NOT NULL AUTO_INCREMENT,

                                      public_id VARCHAR(36) NOT NULL,

                                      call_public_id VARCHAR(100) NOT NULL,

                                      tenant_id VARCHAR(100) NOT NULL,

                                      agent_id VARCHAR(100),

                                      flow_public_id VARCHAR(100),

                                      language VARCHAR(50),

                                      stt_provider VARCHAR(50),

                                      llm_provider VARCHAR(50),

                                      tts_provider VARCHAR(50),

                                      stt_latency_ms BIGINT NOT NULL DEFAULT 0,

                                      llm_latency_ms BIGINT NOT NULL DEFAULT 0,

                                      tts_latency_ms BIGINT NOT NULL DEFAULT 0,

                                      first_transcript_latency_ms BIGINT NOT NULL DEFAULT 0,

                                      first_audio_latency_ms BIGINT NOT NULL DEFAULT 0,

                                      total_duration_ms BIGINT NOT NULL DEFAULT 0,

                                      total_turns INT NOT NULL DEFAULT 0,

                                      interruption_count INT NOT NULL DEFAULT 0,

                                      error_count INT NOT NULL DEFAULT 0,

                                      transfer_count INT NOT NULL DEFAULT 0,

                                      completion_status VARCHAR(30),

                                      quality_score DECIMAL(5,2),

                                      is_active INT NOT NULL DEFAULT 1,

                                      created_at DATETIME NOT NULL,

                                      created_by BIGINT NOT NULL,

                                      updated_at DATETIME NULL,

                                      updated_by BIGINT NULL,

                                      is_deleted INT NOT NULL DEFAULT 0,

                                      deleted_at DATETIME NULL,

                                      PRIMARY KEY (id),

                                      UNIQUE KEY uk_quality_public_id (public_id),

                                      UNIQUE KEY uk_quality_call_id (call_public_id),

                                      INDEX idx_quality_tenant (tenant_id),

                                      INDEX idx_quality_agent (agent_id),

                                      INDEX idx_quality_created (created_at),

                                      INDEX idx_quality_status (completion_status),

                                      INDEX idx_quality_tenant_created (tenant_id, created_at)

);