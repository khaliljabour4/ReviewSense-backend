-- ============================================================================
-- ReviewSense — DRAFT ingestion schema (Phase 0 proposal ONLY)
-- ============================================================================
-- DO NOT move this file to src/main/resources/db/migration until:
--   * D-ING-10 is signed (Flyway adoption + module version range allocated);
--   * table/column names are confirmed with Omayma (tenants table/PK);
--   * the team agrees on baseline handling for existing V3__reviews_processing.sql.
-- Target database: PostgreSQL 16.
--
-- Tenant FKs to the tenants table are intentionally omitted: the Tenant entity
-- and tenants table do not exist yet (owner: Omayma). A follow-up migration
-- must add FOREIGN KEY (tenant_id) REFERENCES <tenants_table>(id) on all five
-- tables once that table exists.
--
-- API enum values are uppercase strings. PKs are application-generated UUIDs.
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. data_source
-- ----------------------------------------------------------------------------
CREATE TABLE data_source (
    id          UUID         NOT NULL,
    tenant_id   UUID         NOT NULL,
    name        VARCHAR(150) NOT NULL,
    type        VARCHAR(16)  NOT NULL,
    description VARCHAR(500),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_data_source PRIMARY KEY (id),
    CONSTRAINT uk_data_source_tenant_name UNIQUE (tenant_id, name),
    CONSTRAINT ck_data_source_type CHECK (type IN ('CSV', 'XLSX', 'EXTERNAL'))
);

CREATE INDEX idx_data_source_tenant_created ON data_source (tenant_id, created_at DESC);

-- ----------------------------------------------------------------------------
-- 2. uploaded_file
--    detected_columns: JSONB array of {"name": ..., "index": ..., "inferredType": ...}
--    sample_rows:      JSONB array of string arrays, first <= 20 data rows
-- ----------------------------------------------------------------------------
CREATE TABLE uploaded_file (
    id                UUID          NOT NULL,
    tenant_id         UUID          NOT NULL,
    source_id         UUID          NOT NULL,
    original_filename VARCHAR(255)  NOT NULL,
    object_key        VARCHAR(1024) NOT NULL,
    mime_type         VARCHAR(127)  NOT NULL,
    size_bytes        BIGINT        NOT NULL,
    checksum          VARCHAR(64)   NOT NULL,
    encoding          VARCHAR(32)   NOT NULL,
    delimiter         VARCHAR(4),
    detected_columns  JSONB         NOT NULL,
    sample_rows       JSONB         NOT NULL,
    data_row_count    INTEGER       NOT NULL DEFAULT 0,
    uploaded_by       UUID,
    uploaded_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT pk_uploaded_file PRIMARY KEY (id),
    CONSTRAINT fk_uploaded_file_source FOREIGN KEY (source_id)
        REFERENCES data_source (id) ON DELETE RESTRICT,
    CONSTRAINT uk_uploaded_file_object_key UNIQUE (object_key),
    -- D-ING-13 proposal: idempotent re-upload of identical bytes to the same source.
    CONSTRAINT uk_uploaded_file_tenant_source_checksum UNIQUE (tenant_id, source_id, checksum),
    CONSTRAINT ck_uploaded_file_size CHECK (size_bytes > 0),
    CONSTRAINT ck_uploaded_file_checksum CHECK (char_length(checksum) = 64),
    CONSTRAINT ck_uploaded_file_data_row_count CHECK (data_row_count >= 0)
);

CREATE INDEX idx_uploaded_file_tenant_source  ON uploaded_file (tenant_id, source_id);
CREATE INDEX idx_uploaded_file_tenant_created ON uploaded_file (tenant_id, created_at DESC);

-- ----------------------------------------------------------------------------
-- 3. column_mapping
-- ----------------------------------------------------------------------------
CREATE TABLE column_mapping (
    id               UUID         NOT NULL,
    tenant_id        UUID         NOT NULL,
    uploaded_file_id UUID         NOT NULL,
    source_column    VARCHAR(255) NOT NULL,
    target_field     VARCHAR(32)  NOT NULL,
    required         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_column_mapping PRIMARY KEY (id),
    CONSTRAINT fk_column_mapping_uploaded_file FOREIGN KEY (uploaded_file_id)
        REFERENCES uploaded_file (id) ON DELETE CASCADE,
    CONSTRAINT uk_column_mapping_file_column UNIQUE (uploaded_file_id, source_column),
    CONSTRAINT uk_column_mapping_file_target UNIQUE (uploaded_file_id, target_field),
    CONSTRAINT ck_column_mapping_target_field CHECK (target_field IN
        ('REVIEW_TEXT', 'RATING', 'REVIEW_DATE', 'EXTERNAL_ID', 'LANGUAGE'))
);

CREATE INDEX idx_column_mapping_tenant_file ON column_mapping (tenant_id, uploaded_file_id);

-- ----------------------------------------------------------------------------
-- 4. ingestion_job
--    One job per uploaded file (D-ING-14); retries reuse the same row.
--    uploaded_file_id is nullable only to preserve the logical UML relation
--    UploadedFile 0..1 -- * IngestionJob for future non-file (EXTERNAL) jobs;
--    every job created by the v1 confirm flow sets it.
-- ----------------------------------------------------------------------------
CREATE TABLE ingestion_job (
    id               UUID         NOT NULL,
    tenant_id        UUID         NOT NULL,
    source_id        UUID         NOT NULL,
    uploaded_file_id UUID,
    status           VARCHAR(24)  NOT NULL,
    received_count   INTEGER      NOT NULL DEFAULT 0,
    accepted_count   INTEGER      NOT NULL DEFAULT 0,
    rejected_count   INTEGER      NOT NULL DEFAULT 0,
    duplicate_count  INTEGER      NOT NULL DEFAULT 0,
    error_code       VARCHAR(64),
    error_message    VARCHAR(1000),
    started_at       TIMESTAMPTZ,
    completed_at     TIMESTAMPTZ,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_ingestion_job PRIMARY KEY (id),
    CONSTRAINT fk_ingestion_job_source FOREIGN KEY (source_id)
        REFERENCES data_source (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ingestion_job_uploaded_file FOREIGN KEY (uploaded_file_id)
        REFERENCES uploaded_file (id) ON DELETE CASCADE,
    CONSTRAINT uk_ingestion_job_uploaded_file UNIQUE (uploaded_file_id),
    CONSTRAINT ck_ingestion_job_status CHECK (status IN
        ('PENDING', 'VALIDATING', 'PROCESSING', 'COMPLETED', 'PARTIALLY_COMPLETED', 'FAILED')),
    CONSTRAINT ck_ingestion_job_counts CHECK (
        received_count >= 0 AND accepted_count >= 0
        AND rejected_count >= 0 AND duplicate_count >= 0
    )
);

CREATE INDEX idx_ingestion_job_tenant_source  ON ingestion_job (tenant_id, source_id);
CREATE INDEX idx_ingestion_job_tenant_status  ON ingestion_job (tenant_id, status);
CREATE INDEX idx_ingestion_job_tenant_created ON ingestion_job (tenant_id, created_at DESC);

-- ----------------------------------------------------------------------------
-- 5. rejected_row
--    row_number = 1-based physical row in the source file (header = row 1,
--    first data row = row 2). raw_row is truncated to 500 chars by the service.
-- ----------------------------------------------------------------------------
CREATE TABLE rejected_row (
    id               UUID         NOT NULL,
    tenant_id        UUID         NOT NULL,
    ingestion_job_id UUID         NOT NULL,
    row_number       INTEGER      NOT NULL,
    reason_code      VARCHAR(48)  NOT NULL,
    reason_message   VARCHAR(500) NOT NULL,
    raw_row          TEXT,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_rejected_row PRIMARY KEY (id),
    CONSTRAINT fk_rejected_row_ingestion_job FOREIGN KEY (ingestion_job_id)
        REFERENCES ingestion_job (id) ON DELETE CASCADE,
    CONSTRAINT ck_rejected_row_row_number CHECK (row_number >= 1)
);

CREATE INDEX idx_rejected_row_tenant_job ON rejected_row (tenant_id, ingestion_job_id);
CREATE INDEX idx_rejected_row_job_row    ON rejected_row (ingestion_job_id, row_number);
