# 02 — Ingestion Data Model, State Machine & Validation (Proposal)

**Status:** PROPOSED — needs sign-off from **Omayma** (tenant model / table names), **Adam** (shared enums / `review.source_id`), **team** (Flyway, retention, `EXTERNAL` ownership)
**Related decisions:** D-ING-10, D-ING-13, D-ING-14, D-ING-15, D-ING-16, D-ING-17, D-ING-18
**References:** PDF pp. 7–8 (entities), p. 19 (enums / job distinction), p. 20 (database model additions), p. 21 (tests, migration rules)
**Draft DDL:** [`draft_ingestion_schema.sql`](draft_ingestion_schema.sql) — **DRAFT ONLY, not a Flyway migration yet**

---

## 1. Scope and ownership

Abdo owns exactly these 5 entities/tables (PDF pp. 7–8, p. 20):

| Entity | Table (proposed) | Purpose |
|---|---|---|
| `DataSource` | `data_source` | Tenant-owned review source definition |
| `UploadedFile` | `uploaded_file` | Original upload metadata + storage object key + parsed preview |
| `ColumnMapping` | `column_mapping` | Source column → canonical field mapping |
| `IngestionJob` | `ingestion_job` | One ingestion run per uploaded file: status + counters |
| `RejectedRow` | `rejected_row` | Rejected-row report with reason code/message |

Enums owned: `SourceType { CSV, XLSX, EXTERNAL }`, `IngestionStatus { PENDING, VALIDATING, PROCESSING, COMPLETED, PARTIALLY_COMPLETED, FAILED }` (already exist in `ingestion/entity/`).
New helper enum proposed for mapping targets: `TargetField { REVIEW_TEXT, RATING, REVIEW_DATE, EXTERNAL_ID, LANGUAGE }` (persisted as string in `column_mapping.target_field`).

PDF p. 20 relations preserved:
- `Tenant 1—* DataSource`
- `DataSource 1—* UploadedFile`
- `UploadedFile 1—* ColumnMapping`
- `DataSource 1—* IngestionJob`
- `UploadedFile 0..1—* IngestionJob` (0..1 to allow future non-file jobs; in v1 every job created by confirm has a file)
- `IngestionJob 1—* RejectedRow`

**Out of scope for ingestion:** `ProcessingJob`, `ProcessingStatus`, `Review`, `ReviewAnalysis`, `AspectResult` (Adam); `Tenant`, `Membership` (Omayma); `Integration*` (Hiba). Ingestion never writes to those tables/repositories. Hand-off is only through `ReviewImportService.importReviews(...)`.

---

## 2. Conventions

- **PK:** `UUID`, application-generated (`@GeneratedValue(strategy = GenerationType.UUID)` like existing `Review`).
- **Tenant scoping:** `tenant_id UUID NOT NULL` on **all five tables** (defense in depth); every repository query includes `tenant_id`. No client-supplied tenant id is trusted (PDF p. 19).
- **Tenant FK:** no physical FK to `tenants` yet, because `Table Tenant` / `tenants` does not exist (`Tenant.java` is an empty stub). Add FK in a follow-up migration once Omayma's entity/table lands (D-ING-10 dependency). Table/column names to be confirmed with Omayma.
- **Timestamps:** `TIMESTAMPTZ` in PostgreSQL, `Instant` in Java, always UTC. `created_at` / `updated_at` on every table (`@PrePersist` / `@PreUpdate` like `Review`); `uploaded_at` on `uploaded_file`; `started_at` / `completed_at` on `ingestion_job`.
- **Enums:** persisted as uppercase `VARCHAR` (`@Enumerated(EnumType.STRING)`) with `CHECK` constraint in DDL; API/event values are uppercase strings (PDF p.19).
- **Naming:** snake_case tables/columns, singular table names (consistent with `review`, `processing_job`). Constraint prefixes: `pk_`, `uk_`, `fk_`, `ck_`, `idx_`.
- **JSON columns:** `detected_columns JSONB`, `sample_rows JSONB` (PostgreSQL); H2-based unit tests may use Hibernate-generated schema; migration tests run against PostgreSQL.
- **Child tables** (`column_mapping`, `rejected_row`) carry `tenant_id` as well as their parent FK, so tenant-scoped queries never require trusting a parent lookup alone.
- **JPA style:** match existing entities (`@Entity`, `@Table`, Lombok `@Getter @Setter @NoArgsConstructor(access = AccessLevel.PROTECTED)`, explicit `@Column` names).

---

## 3. Table dictionary

### 3.1 `data_source` (entity `DataSource`)

| Column | Type | Null | Notes |
|---|---|---|---|
| `id` | `UUID` | no | PK |
| `tenant_id` | `UUID` | no | tenant scope; FK to tenants table deferred |
| `name` | `VARCHAR(150)` | no | trimmed, 1..150; unique per tenant (`D-ING-16`) |
| `type` | `VARCHAR(16)` | no | `CSV`, `XLSX`, `EXTERNAL` (CHECK); API v1 creates `CSV`/`XLSX` only (`D-ING-17`) |
| `description` | `VARCHAR(500)` | yes | optional |
| `created_at` | `TIMESTAMPTZ` | no | |
| `updated_at` | `TIMESTAMPTZ` | no | |

Constraints/indexes: `uk_data_source_tenant_name (tenant_id, name)`, `ck_data_source_type`, `idx_data_source_tenant_created (tenant_id, created_at DESC)`.

### 3.2 `uploaded_file` (entity `UploadedFile`)

| Column | Type | Null | Notes |
|---|---|---|---|
| `id` | `UUID` | no | PK; assigned before storage write so the object key contains the file id |
| `tenant_id` | `UUID` | no | tenant scope |
| `source_id` | `UUID` | no | FK `data_source(id)` (`ON DELETE RESTRICT`) |
| `original_filename` | `VARCHAR(255)` | no | display name only; directory components stripped; never used as a path |
| `object_key` | `VARCHAR(1024)` | no | unique; pattern `tenants/{tenantId}/sources/{sourceId}/uploads/{fileId}/{sanitizedFilename}` |
| `mime_type` | `VARCHAR(127)` | no | validated/detected MIME |
| `size_bytes` | `BIGINT` | no | `> 0`; max 10 MB policy (`D-ING-12`) |
| `checksum` | `VARCHAR(64)` | no | lowercase hex SHA-256 of raw uploaded bytes |
| `encoding` | `VARCHAR(32)` | no | e.g. `UTF-8` (CSV validated; XLSX derived) |
| `delimiter` | `VARCHAR(4)` | yes | CSV delimiter (`,`, `;`, `\t`); NULL for XLSX |
| `detected_columns` | `JSONB` | no | array `[{"name":"Review text","index":0,"inferredType":"STRING"}, ...]`; filled at upload time |
| `sample_rows` | `JSONB` | no | array of string arrays, first ≤ 20 data rows (raw cell strings) |
| `data_row_count` | `INTEGER` | no | total data rows parsed (excluding header), `>= 0`; lets `GET /uploads/{fileId}/columns` derive `truncated = data_row_count > sampleLimit` without re-reading the file (added during Phase 2 implementation) |
| `uploaded_by` | `UUID` | yes | authenticated user id (logical reference to `users.id`; no cross-module FK) |
| `uploaded_at` | `TIMESTAMPTZ` | no | |
| `created_at` | `TIMESTAMPTZ` | no | |
| `updated_at` | `TIMESTAMPTZ` | no | |

Constraints/indexes:
- `uk_uploaded_file_object_key (object_key)`
- proposed `uk_uploaded_file_tenant_source_checksum (tenant_id, source_id, checksum)` (`D-ING-13` — if rejected, drop this constraint)
- `ck_uploaded_file_size (size_bytes > 0)`, `ck_uploaded_file_checksum (char_length(checksum) = 64)`, `ck_uploaded_file_data_row_count (data_row_count >= 0)`
- `idx_uploaded_file_tenant_source (tenant_id, source_id)`, `idx_uploaded_file_tenant_created (tenant_id, created_at DESC)`

**Header normalization (proposed, applies to CSV and XLSX):** trim header cells; blank header → `column_{index+1}` (1-based index); duplicate names after trimming (case-sensitive) → append `_2`, `_3`, ... left to right. `detected_columns[].name` and `ColumnMapping.sourceColumn` use the **normalized** names, so mapping never depends on raw header text. Column count = header cell count; data rows are aligned by index.

**Derived file status (not persisted; returned by API):**

| Derived status | Condition (evaluated in order) |
|---|---|
| `INGESTING` | an `ingestion_job` exists and its status ∈ `PENDING`, `VALIDATING`, `PROCESSING` |
| `INGESTED` | job exists and status ∈ `COMPLETED`, `PARTIALLY_COMPLETED` |
| `FAILED` | job exists and status = `FAILED` (mapping may be edited; `confirm` retries) |
| `MAPPED` | no job exists and at least one `column_mapping` row exists for the file |
| `PARSED` | no job exists and no mapping rows yet (columns/sample preview available) |

### 3.3 `column_mapping` (entity `ColumnMapping`)

| Column | Type | Null | Notes |
|---|---|---|---|
| `id` | `UUID` | no | PK |
| `tenant_id` | `UUID` | no | tenant scope |
| `uploaded_file_id` | `UUID` | no | FK `uploaded_file(id) ON DELETE CASCADE` |
| `source_column` | `VARCHAR(255)` | no | normalized source header name |
| `target_field` | `VARCHAR(32)` | no | CHECK in `REVIEW_TEXT`, `RATING`, `REVIEW_DATE`, `EXTERNAL_ID`, `LANGUAGE` |
| `required` | `BOOLEAN` | no | default `FALSE`; service sets `TRUE` only for `REVIEW_TEXT` |
| `created_at` | `TIMESTAMPTZ` | no | |
| `updated_at` | `TIMESTAMPTZ` | no | |

Constraints/indexes:
- `uk_column_mapping_file_column (uploaded_file_id, source_column)` — one target per source column
- `uk_column_mapping_file_target (uploaded_file_id, target_field)` — at most one source column per canonical field
- `ck_column_mapping_target_field`
- `idx_column_mapping_tenant_file (tenant_id, uploaded_file_id)`

`PUT /uploads/{fileId}/mapping` replaces the full mapping atomically (delete + insert in one transaction) and is only allowed while no job exists **or** the job status is `FAILED`; otherwise `409 MAPPING_LOCKED`.

### 3.4 `ingestion_job` (entity `IngestionJob`)

| Column | Type | Null | Notes |
|---|---|---|---|
| `id` | `UUID` | no | PK |
| `tenant_id` | `UUID` | no | tenant scope |
| `source_id` | `UUID` | no | FK `data_source(id)` (`ON DELETE RESTRICT`) |
| `uploaded_file_id` | `UUID` | yes | FK `uploaded_file(id) ON DELETE CASCADE`; **UNIQUE**; NULL reserved for future non-file jobs (v1 always set) |
| `status` | `VARCHAR(24)` | no | CHECK in the 6 `IngestionStatus` values |
| `received_count` | `INTEGER` | no | default 0, `>= 0` |
| `accepted_count` | `INTEGER` | no | default 0, `>= 0` |
| `rejected_count` | `INTEGER` | no | default 0, `>= 0` |
| `duplicate_count` | `INTEGER` | no | default 0, `>= 0` |
| `error_code` | `VARCHAR(64)` | yes | set when `FAILED`; cleared on retry |
| `error_message` | `VARCHAR(1000)` | yes | human-readable; no stack traces / secrets |
| `started_at` | `TIMESTAMPTZ` | yes | when processing starts |
| `completed_at` | `TIMESTAMPTZ` | yes | when a terminal state is reached |
| `created_at` | `TIMESTAMPTZ` | no | |
| `updated_at` | `TIMESTAMPTZ` | no | |

Constraints/indexes:
- `uk_ingestion_job_uploaded_file (uploaded_file_id)` — at most one ingestion job per uploaded file (`D-ING-14`); retries reuse the same row
- `ck_ingestion_job_status`, `ck_ingestion_job_counts`
- `idx_ingestion_job_tenant_source (tenant_id, source_id)`, `idx_ingestion_job_tenant_status (tenant_id, status)`, `idx_ingestion_job_tenant_created (tenant_id, created_at DESC)`

Invariant (enforced by service at terminal success states, checked in tests): `received_count = accepted_count + rejected_count + duplicate_count`. Not enforced while `FAILED` (partial work before failure may be reflected).

### 3.5 `rejected_row` (entity `RejectedRow`)

| Column | Type | Null | Notes |
|---|---|---|---|
| `id` | `UUID` | no | PK |
| `tenant_id` | `UUID` | no | tenant scope |
| `ingestion_job_id` | `UUID` | no | FK `ingestion_job(id) ON DELETE CASCADE` |
| `row_number` | `INTEGER` | no | 1-based physical row in the source file; header row = 1, first data row = 2 (`CHECK >= 1`) |
| `reason_code` | `VARCHAR(48)` | no | closed list, section 5 |
| `reason_message` | `VARCHAR(500)` | no | human-readable explanation |
| `raw_row` | `TEXT` | yes | offending row as text, truncated to 500 chars by the service; contains untrusted data — render as text only (`D-ING-15`) |
| `created_at` | `TIMESTAMPTZ` | no | |

Constraints/indexes:
- `ck_rejected_row_row_number (row_number >= 1)`
- `idx_rejected_row_tenant_job (tenant_id, ingestion_job_id)`, `idx_rejected_row_job_row (ingestion_job_id, row_number)`
- No unique `(ingestion_job_id, row_number)`: a row is expected to produce one rejection (first blocking reason), but if Adam's `ImportResult` returns more than one item for the same input index, every item is stored.

**Row number mapping from Adam's `ImportResult.RejectedItem.inputIndex`:** each batch covers consecutive data rows, batch `offset` = number of data rows before this batch (0 for the first batch); `rowNumber = batchOffset + inputIndex + 2`. Example: first batch, `inputIndex = 0` → row 2.

---

## 4. `IngestionStatus` state machine (proposal — D-ING-18)

```
PENDING ──▶ VALIDATING ──▶ PROCESSING ──▶ COMPLETED
                │                ├──────▶ PARTIALLY_COMPLETED
                │                └──────▶ FAILED
                └────────────────────────▶ FAILED

FAILED ──(confirm retry)──▶ PENDING      (same job row; counters + rejected rows reset)
```

| From | To | When |
|---|---|---|
| `PENDING` | `VALIDATING` | Worker starts: load mapping + iterate stored file rows |
| `VALIDATING` | `PROCESSING` | File-level + mapping checks pass; row validation/import batches begin |
| `VALIDATING` | `FAILED` | Missing/invalid mapping, `EMPTY_FILE`, `STORAGE_ERROR`, `MALFORMED_*`, `UNSUPPORTED_ENCODING` |
| `PROCESSING` | `COMPLETED` | Processing finished and `rejectedCount == 0` (even if `duplicateCount > 0`, including the all-duplicate case) |
| `PROCESSING` | `PARTIALLY_COMPLETED` | Processing finished, `acceptedCount > 0` and `rejectedCount > 0` |
| `PROCESSING` | `FAILED` | Unrecoverable error: `acceptedCount == 0` and `rejectedCount > 0`, or `ImportFailed` / unexpected exception (`IMPORT_FAILED`, `INTERNAL_ERROR`) |
| `FAILED` | `PENDING` | Explicit retry through `POST /uploads/{fileId}/confirm` (only if mapping still valid) |
| any non-terminal | unchanged | Repeated `confirm` returns the current job representation; no second job, no parallel run |
| `COMPLETED` / `PARTIALLY_COMPLETED` | — | Terminal; repeated `confirm` returns the job unchanged and **never** calls `ReviewImportService` again |

Rules:
- `IngestionJob` is **not** `ProcessingJob`: a completed ingestion does not imply AI analysis has completed (PDF p.19). Never reuse `ProcessingStatus`.
- `EMPTY_FILE` (no data rows after header) is `FAILED` with `errorCode = "EMPTY_FILE"`; it is not a successful 0-row import.
- `FAILED` is retryable; `COMPLETED` and `PARTIALLY_COMPLETED` are terminal.
- On retry: in a single transaction, reset `accepted/rejected/duplicate/received` to 0, clear `error_code`/`error_message`/`started_at`/`completed_at`, delete all `rejected_row` for the job, set status `PENDING`; then process again. Because Adam deduplicates, rows already persisted before a mid-run failure come back as `duplicate_count` on retry — no duplicate reviews are created (acceptance test, PDF p.21).
- Concurrency: `confirm` locks the `uploaded_file` row (`SELECT ... FOR UPDATE` / pessimistic write) before checking/creating the job; `uk_ingestion_job_uploaded_file` is the DB backstop.
- `started_at` is set when the job first enters `VALIDATING`; `completed_at` is set on entering `COMPLETED`, `PARTIALLY_COMPLETED` or `FAILED`.

---

## 5. Reason codes and validation rules

### 5.1 Row-level reason codes (`rejected_row.reason_code`, closed list v1)

| Code | When | Raised by |
|---|---|---|
| `EMPTY_TEXT` | mapped `review_text` is empty/blank (keep Adam's existing code to avoid duplicates) | Abdo and Adam |
| `TEXT_TOO_LONG` | `reviewText` length > 10,000 chars (`D-ING-04`) | Abdo |
| `INVALID_RATING` | rating cell present but not an integer in 1..5 (`"5.0"`, `"five"`, `0`, `6` rejected; empty cell → `null`) | Abdo |
| `INVALID_REVIEW_DATE` | review_date cell present but not parseable ISO-8601/date/datetime | Abdo |
| `INVALID_LANGUAGE` | language cell present but not a 2-letter ISO 639-1 code (normalized lowercase) | Abdo |
| `EXTERNAL_ID_TOO_LONG` | `externalReviewId` trimmed length > 255 | Abdo |
| `ROW_FIELD_COUNT_MISMATCH` | CSV data row cell count ≠ header column count | Abdo |
| `UNKNOWN_ROW_ERROR` | unexpected validation exception while processing a row | Abdo |
| `UNSUPPORTED_SCHEMA_VERSION` | (Adam defensive check, if adopted) `schemaVersion != "1"` | Adam |

Parsing policy for mapped cells (proposed): empty cell means `null` for optional fields (`rating`, `review_date`, `external_id`, `language`); `review_text` empty → `EMPTY_TEXT`. For `rating`, only integer strings `1`..`5` are accepted (no decimals); surrounding whitespace is trimmed.

### 5.2 File/job-level error codes (`ingestion_job.error_code`, closed list v1)

`EMPTY_FILE`, `UNSUPPORTED_FILE_TYPE`, `FILE_TOO_LARGE`, `UNSUPPORTED_ENCODING`, `MALFORMED_CSV`, `MALFORMED_XLSX`, `MISSING_MAPPING`, `STORAGE_ERROR`, `IMPORT_FAILED`, `INTERNAL_ERROR`.

### 5.3 Validation flow inside an ingestion run

1. Load `uploaded_file` (tenant-scoped) + `column_mapping`; require `REVIEW_TEXT` mapping; otherwise `FAILED` with `MISSING_MAPPING`.
2. Read the original file through the storage port; parse all data rows. `received_count = number of data rows`.
3. For each data row (1-based data index → `rowNumber = dataIndex + 2`):
   - validate mapped cells (`05.1`); invalid → insert `rejected_row` (first blocking reason) and `rejected_count++`;
   - valid → build `CanonicalReviewDto` v1 (`eventId`, `externalReviewId`, `reviewText`, `rating`, `reviewDate`, `language`, `ingestedAt`, `schemaVersion="1"`).
4. Chunk canonical records into consecutive batches of ≤ 500 (`D-ING-05`), preserving order; for each batch call `ReviewImportService.importReviews(tenantId, sourceId, batch)`.
5. Add `acceptedCount`, `duplicateCount` from `ImportResult`; map each `RejectedItem` to `rejected_row` (`rowNumber = batchOffset + inputIndex + 2`, `reasonCode`, `message`) and increment `rejected_count`.
6. On completion set status per section 4, set `completed_at`, verify the counter invariant; on exception set `FAILED` + `error_code` (`IMPORT_FAILED` for import exceptions, `INTERNAL_ERROR` otherwise).
7. At most one `rejected_row` per invalid source row is produced by Abdo validation; multiple rows for the same `row_number` are only possible if Adam returns multiple rejected items for one input index.

**Untrusted input / formula injection (PDF p.7):** uploaded content is never executed or interpreted as a formula. CSV/XLSX cell text is stored/returned as plain strings (JSON). Any spreadsheet/CSV export generated by the server (including a future rejections export) must neutralize cells beginning with `=`, `+`, `-`, `@`, tab (`\t`) or carriage return (`\r`) — prefix `'` (or equivalent documented escaping) before export. Filenames are sanitized (strip path separators/control chars) and never used as filesystem paths outside the sanitized `object_key`.

---

## 6. Upload, duplicate-upload and idempotence rules

- **Upload** (`POST /uploads`): validate source ownership → validate file basics → parse header + up to 20 sample rows (parse error rejects upload with `422`, nothing persisted) → `fileId = UUID.randomUUID()` → store bytes via storage port under the tenant-scoped key → insert `uploaded_file`. If the DB insert fails after storage, delete the stored object (best effort).
- **Duplicate upload** (`D-ING-13`): if `uploaded_file` already exists with `(tenant_id, source_id, checksum)`, return that existing metadata with `200 OK` (no new object, no new row). A different source with the same bytes is allowed.
- **Mapping edit** (`PUT /uploads/{fileId}/mapping`): allowed while no job exists or the existing job is `FAILED`; otherwise `409 MAPPING_LOCKED`.
- **Confirm** (`POST /uploads/{fileId}/confirm`): idempotent per section 4 of the state machine. First call creates the job and starts it; repeated calls return the existing job; after `FAILED`, the same call retries the same job row. No scenario creates a second job or re-imports after a successful run.

---

## 7. Flyway / migration notes (D-ING-10)

- Flyway is **not** in `pom.xml` today; the only migration is `V3__reviews_processing.sql` (no V1/V2) and it has never been applied. Dev uses `spring.jpa.hibernate.ddl-auto=update`, prod uses `validate` → prod will fail to start until migrations are real.
- Team decision needed: add Flyway dependency, agree baseline handling for existing DBs (`flyway.baseline-on-migrate` or clean dev DB), and allocate module-prefixed version numbers in a shared register (PDF p.21).
- Proposed placeholder: `V10__ingestion_schema.sql` (the number `10` is only a placeholder; do not use until allocated). The draft lives in this docs folder on purpose so it is not picked up by Flyway.
- `draft_ingestion_schema.sql` targets PostgreSQL 16 and assumes no `tenants` table exists. After Omayma's tenant migration lands, add `ALTER TABLE ... ADD CONSTRAINT fk_*_tenant FOREIGN KEY (tenant_id) REFERENCES <tenants_table>(id)` in a follow-up migration — confirm actual table/PK name with Omayma.
- H2-based unit/API tests may let Hibernate create the schema (`ddl-auto=create-drop`); repository/migration tests must run against PostgreSQL (compose service `postgres:16-alpine` is already running locally) to prove constraints/indexes.

---

## 8. UML update proposal (for `ReviewSense-infrastructure` PR, after sign-off)

Proposed additions to `ReviewSense-infrastructure/docs/diagrmas/ReviewSense_Class_Diagram.puml` (package `INGESTION — Abdo`): add `tenantId` and timestamps to every class, add new fields listed above, add `TargetField` enum; keep the six PDF relations.

```puml
package "INGESTION — Abdo" {
  class DataSource {
    +UUID id
    +UUID tenantId
    +String name
    +SourceType type
    +String description
    +Instant createdAt
    +Instant updatedAt
  }
  class UploadedFile {
    +UUID id
    +UUID tenantId
    +UUID sourceId
    +String originalFilename
    +String objectKey
    +String mimeType
    +Long sizeBytes
    +String checksum
    +String encoding
    +String delimiter
    +Json detectedColumns
    +Json sampleRows
    +UUID uploadedBy
    +Instant uploadedAt
    +Instant createdAt
    +Instant updatedAt
  }
  class ColumnMapping {
    +UUID id
    +UUID tenantId
    +UUID uploadedFileId
    +String sourceColumn
    +TargetField targetField
    +Boolean required
    +Instant createdAt
    +Instant updatedAt
  }
  class IngestionJob {
    +UUID id
    +UUID tenantId
    +UUID sourceId
    +UUID uploadedFileId
    +IngestionStatus status
    +Integer receivedCount
    +Integer acceptedCount
    +Integer rejectedCount
    +Integer duplicateCount
    +String errorCode
    +String errorMessage
    +Instant startedAt
    +Instant completedAt
    +Instant createdAt
    +Instant updatedAt
  }
  class RejectedRow {
    +UUID id
    +UUID tenantId
    +UUID ingestionJobId
    +Integer rowNumber
    +String reasonCode
    +String reasonMessage
    +String rawRow
    +Instant createdAt
  }
  enum SourceType { CSV XLSX EXTERNAL }
  enum IngestionStatus { PENDING VALIDATING PROCESSING COMPLETED PARTIALLY_COMPLETED FAILED }
  enum TargetField { REVIEW_TEXT RATING REVIEW_DATE EXTERNAL_ID LANGUAGE }

  Tenant "1" -- "0..*" DataSource
  DataSource "1" -- "0..*" UploadedFile
  UploadedFile "1" -- "0..*" ColumnMapping
  DataSource "1" -- "0..*" IngestionJob
  UploadedFile "0..1" -- "0..*" IngestionJob
  IngestionJob "1" -- "0..*" RejectedRow
  DataSource ..> SourceType
  IngestionJob ..> IngestionStatus
  ColumnMapping ..> TargetField
}
```

---

## 9. Privacy, retention and open points

- Uploaded files, `raw_row` and sample rows can contain personal data. Access is tenant-scoped only; audit events (Nora) must not include review text or raw rows (PDF p.20).
- Proposed deletion workflow (no delete endpoint among the 9 v1 endpoints): deleting an upload/source via future admin flow removes the storage object **and** deletes DB rows (cascades: `uploaded_file` → `column_mapping`, `ingestion_job` → `rejected_row`). Tenant offboarding must delete all MinIO objects under `tenants/{tenantId}/`.
- Retention period, `raw_row` retention, and whether `raw_row` is stored at all are open (`D-ING-15`); assess Moroccan Law 09-08 / CNDP requirements before production (PDF p.20).
- Backups/restores and MinIO object lifecycle are team/infra responsibilities; `sample_rows` is capped at 20 rows to limit exposure.

### Open decisions for this document

| ID | Question | Proposed default | Approver |
|---|---|---|---|
| D-ING-13 | Duplicate upload policy | `UNIQUE (tenant_id, source_id, checksum)`; repeat upload returns existing file (`200`) | Abdo, Adam |
| D-ING-14 | Job-per-file and retry semantics | One job per uploaded file (`UNIQUE uploaded_file_id`); retries reuse the row; mapping editable only before first job or when `FAILED` | Team |
| D-ING-15 | Retention / `raw_row` policy | Keep `raw_row` truncated to 500 chars; hard-delete storage + DB via cascades on deletion; no auto-expiry in MVP | Team (privacy) |
| D-ING-16 | Source naming | `name` unique per tenant (`UNIQUE (tenant_id, name)`) | Abdo |
| D-ING-17 | `SourceType.EXTERNAL` ownership | Enum keeps `EXTERNAL`; ingestion API v1 creates `CSV`/`XLSX` only; external sources coordinated with Hiba | Hiba, Adam |
| D-ING-18 | `IngestionStatus` transitions + `PARTIALLY_COMPLETED` rule | As in section 4 | Team, Adam |
| D-ING-10 | Flyway + version range + tenant FK timing | Adopt Flyway; allocate e.g. `V10__ingestion_schema.sql`; add tenant FK follow-up after Omayma's table | Team, Omayma |
