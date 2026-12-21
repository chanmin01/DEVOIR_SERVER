CREATE TABLE IF NOT EXISTS rag_documents (
                                             id BIGINT NOT NULL AUTO_INCREMENT,
                                             company_id BIGINT NOT NULL,
                                             title VARCHAR(200) NOT NULL,
    source_url VARCHAR(2000) NOT NULL,
    source_url_hash CHAR(64) NOT NULL,
    content_hash CHAR(64) NOT NULL,
    source_type VARCHAR(30) NOT NULL,
    job_role VARCHAR(100) NULL,
    content_text MEDIUMTEXT NOT NULL,
    published_on DATE NULL,
    valid_until DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL,

    PRIMARY KEY (id),

    CONSTRAINT fk_rag_document_company
    FOREIGN KEY (company_id) REFERENCES companies(id),

    CONSTRAINT uk_rag_document_revision
    UNIQUE (company_id, source_url_hash, content_hash),

    INDEX ix_rag_document_company_id (company_id, id)
    );

ALTER TABLE rag_documents
    ADD COLUMN index_token VARCHAR(36) NULL;

ALTER TABLE rag_documents
    ADD COLUMN index_started_at DATETIME(6) NULL;

ALTER TABLE rag_documents
    ADD COLUMN embedding_model VARCHAR(64) NULL;

ALTER TABLE rag_documents
    ADD COLUMN embedding_dimensions INT NULL;

ALTER TABLE rag_documents
    ADD COLUMN index_version VARCHAR(32) NULL;

ALTER TABLE rag_documents
    ADD COLUMN chunk_count INT NOT NULL DEFAULT 0;

ALTER TABLE rag_documents
    ADD COLUMN indexed_at DATETIME(6) NULL;

CREATE INDEX ix_rag_document_search
    ON rag_documents (
                      company_id,
                      active,
                      status,
                      job_role,
                      valid_until
        );

CREATE INDEX ix_rag_document_url_version
    ON rag_documents (
                      company_id,
                      source_url_hash,
                      id
        );

CREATE TABLE rag_chunks (
                            id BIGINT NOT NULL AUTO_INCREMENT,
                            document_id BIGINT NOT NULL,
                            chunk_number INT NOT NULL,
                            content_text TEXT NOT NULL,
                            embedding_json MEDIUMTEXT NOT NULL,

                            PRIMARY KEY (id),

                            CONSTRAINT fk_rag_chunk_document
                                FOREIGN KEY (document_id) REFERENCES rag_documents(id),

                            CONSTRAINT uk_rag_chunk_number
                                UNIQUE (document_id, chunk_number)
);