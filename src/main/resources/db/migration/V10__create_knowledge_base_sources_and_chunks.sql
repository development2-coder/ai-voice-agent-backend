CREATE TABLE IF NOT EXISTS knowledge_base_sources (
                                        id BIGINT NOT NULL AUTO_INCREMENT,
                                        public_id VARCHAR(36) NOT NULL,

                                        knowledge_base_id BIGINT NOT NULL,

                                        source_type VARCHAR(20) NOT NULL,
                                        title VARCHAR(255) NOT NULL,

                                        faq_question TEXT NULL,
                                        source_url VARCHAR(1500) NULL,

                                        file_name VARCHAR(255) NULL,
                                        file_path VARCHAR(1500) NULL,
                                        mime_type VARCHAR(150) NULL,
                                        file_size BIGINT NULL,

                                        extracted_content LONGTEXT NULL,
                                        processing_status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
                                        processing_error TEXT NULL,

                                        is_active INT NOT NULL DEFAULT 1,
                                        is_deleted INT NOT NULL DEFAULT 0,

                                        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                        created_by BIGINT NOT NULL,
                                        updated_at DATETIME NULL,
                                        updated_by BIGINT NULL,
                                        deleted_at DATETIME NULL,

                                        PRIMARY KEY (id),
                                        UNIQUE KEY uk_kb_source_public_id (public_id),

                                        KEY idx_kb_source_parent (
        knowledge_base_id,
        is_deleted,
        is_active
    ),

                                        CONSTRAINT fk_kb_source_knowledge_base
                                            FOREIGN KEY (knowledge_base_id)
                                                REFERENCES knowledge_bases(id)
);

CREATE TABLE IF NOT EXISTS knowledge_base_chunks (
                                       id BIGINT NOT NULL AUTO_INCREMENT,
                                       public_id VARCHAR(36) NOT NULL,

                                       source_id BIGINT NOT NULL,
                                       knowledge_base_id BIGINT NOT NULL,

                                       chunk_index INT NOT NULL,
                                       chunk_content LONGTEXT NOT NULL,

                                       is_active INT NOT NULL DEFAULT 1,
                                       is_deleted INT NOT NULL DEFAULT 0,

                                       created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                       created_by BIGINT NOT NULL,
                                       updated_at DATETIME NULL,
                                       updated_by BIGINT NULL,
                                       deleted_at DATETIME NULL,

                                       PRIMARY KEY (id),
                                       UNIQUE KEY uk_kb_chunk_public_id (public_id),

                                       KEY idx_kb_chunk_source (
        source_id,
        is_deleted,
        is_active
    ),

                                       KEY idx_kb_chunk_parent (
        knowledge_base_id,
        is_deleted,
        is_active
    ),

                                       FULLTEXT KEY ft_kb_chunk_content (chunk_content),

                                       CONSTRAINT fk_kb_chunk_source
                                           FOREIGN KEY (source_id)
                                               REFERENCES knowledge_base_sources(id),

                                       CONSTRAINT fk_kb_chunk_knowledge_base
                                           FOREIGN KEY (knowledge_base_id)
                                               REFERENCES knowledge_bases(id)
);