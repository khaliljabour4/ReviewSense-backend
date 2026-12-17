CREATE TABLE review (
                        id UUID PRIMARY KEY,
                        tenant_id UUID NOT NULL,
                        source_id UUID NOT NULL,
                        external_id VARCHAR(255),
                        content_hash VARCHAR(64) NOT NULL,
                        review_text TEXT NOT NULL,
                        rating INTEGER,
                        review_date TIMESTAMPTZ,
                        language VARCHAR(16),
                        created_at TIMESTAMPTZ NOT NULL,
                        updated_at TIMESTAMPTZ NOT NULL,
                        CONSTRAINT uk_review_tenant_source_external UNIQUE (tenant_id, source_id, external_id),
                        CONSTRAINT uk_review_tenant_source_contenthash UNIQUE (tenant_id, source_id, content_hash)
);
CREATE INDEX idx_review_tenant_created ON review (tenant_id, created_at);
CREATE INDEX idx_review_tenant_source ON review (tenant_id, source_id);

CREATE TABLE review_analysis (
                                 id UUID PRIMARY KEY,
                                 review_id UUID NOT NULL UNIQUE,
                                 sentiment_label VARCHAR(16) NOT NULL,
                                 confidence DOUBLE PRECISION NOT NULL,
                                 language VARCHAR(16),
                                 model_version VARCHAR(64) NOT NULL,
                                 processed_at TIMESTAMPTZ NOT NULL,
                                 created_at TIMESTAMPTZ NOT NULL,
                                 CONSTRAINT fk_review_analysis_review FOREIGN KEY (review_id) REFERENCES review(id) ON DELETE CASCADE
);

CREATE TABLE aspect_result (
                               id UUID PRIMARY KEY,
                               analysis_id UUID NOT NULL,
                               aspect VARCHAR(128) NOT NULL,
                               sentiment_label VARCHAR(16) NOT NULL,
                               confidence DOUBLE PRECISION,
                               snippet TEXT,
                               CONSTRAINT fk_aspect_analysis FOREIGN KEY (analysis_id) REFERENCES review_analysis(id) ON DELETE CASCADE
);

CREATE TABLE processing_job (
                                id UUID PRIMARY KEY,
                                tenant_id UUID NOT NULL,
                                job_type VARCHAR(32) NOT NULL,
                                status VARCHAR(16) NOT NULL,
                                total_items INTEGER NOT NULL DEFAULT 0,
                                processed_items INTEGER NOT NULL DEFAULT 0,
                                failed_items INTEGER NOT NULL DEFAULT 0,
                                retryable BOOLEAN NOT NULL DEFAULT FALSE,
                                error_summary VARCHAR(512),
                                created_at TIMESTAMPTZ NOT NULL,
                                started_at TIMESTAMPTZ,
                                completed_at TIMESTAMPTZ,
                                cancelled_at TIMESTAMPTZ
);

CREATE TABLE processing_job_review (
                                       id UUID PRIMARY KEY,
                                       job_id UUID NOT NULL,
                                       review_id UUID NOT NULL,
                                       status VARCHAR(16) NOT NULL,
                                       processed_at TIMESTAMPTZ,
                                       CONSTRAINT uk_job_review UNIQUE (job_id, review_id),
                                       CONSTRAINT fk_pjr_job FOREIGN KEY (job_id) REFERENCES processing_job(id) ON DELETE CASCADE,
                                       CONSTRAINT fk_pjr_review FOREIGN KEY (review_id) REFERENCES review(id) ON DELETE CASCADE
);

CREATE TABLE processing_error (
                                  id UUID PRIMARY KEY,
                                  job_id UUID NOT NULL,
                                  review_id UUID,
                                  reason_code VARCHAR(32) NOT NULL,
                                  message VARCHAR(1024),
                                  occurred_at TIMESTAMPTZ NOT NULL,
                                  CONSTRAINT fk_error_job FOREIGN KEY (job_id) REFERENCES processing_job(id) ON DELETE CASCADE
);