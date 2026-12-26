CREATE TABLE rag_session_contexts (
                                      session_id BIGINT NOT NULL,
                                      company_id BIGINT NOT NULL,
                                      company_code VARCHAR(40) NOT NULL,
                                      job_role VARCHAR(16) NOT NULL,

                                      status VARCHAR(20) NOT NULL,

                                      operation_token VARCHAR(36) NULL,
                                      started_at DATETIME(6) NULL,
                                      prepared_at DATETIME(6) NULL,

                                      reason VARCHAR(64) NULL,
                                      sources_json MEDIUMTEXT NOT NULL,

                                      embedding_model VARCHAR(64) NULL,
                                      embedding_dimensions INT NULL,
                                      index_version VARCHAR(32) NULL,

                                      created_at DATETIME(6) NOT NULL,

                                      PRIMARY KEY (session_id),

                                      CONSTRAINT fk_rag_context_session
                                          FOREIGN KEY (session_id)
                                              REFERENCES sessions(id)
                                              ON DELETE CASCADE,

                                      CONSTRAINT fk_rag_context_company
                                          FOREIGN KEY (company_id)
                                              REFERENCES companies(id),

                                      INDEX ix_rag_context_company (
        company_id,
        job_role,
        status
    )
);