# 05 — GitHub Issues (Ready to Create)

**Owner:** Abdo
**Source:** PDF p. 22 ("Create one parent issue per module, then create small deliverable issues") and the 8 `[ING]` titles exactly as listed on p. 22.
**Template:** PDF p. 22 — Scope (in/out), API, Data, Security, Tests, Documentation, Dependencies; plus PDF p. 21 acceptance tests.

**Suggested labels:** `module:ingestion`, `owner:abdo`, `phase:2` (or `phase:3` for XLSX completion), `needs-signoff` where a decision is still open.
**Git rules:** one PR per issue targeting `develop` (short-lived branch), at least one peer review, CI green (`./mvnw test`), OpenAPI + module README updated when contracts change, module-prefixed Flyway version from the shared register, no secrets in Git.

## Dependency order

```
ING-0 (parent)
  ├── ING-3 MinIO storage adapter ──┐
  ├── ING-1 DataSource CRUD ────────┼──▶ ING-2 CSV upload and validation
  │                                 │        └──▶ ING-4 detected columns/sample preview
  │                                 │                 └──▶ ING-5 column mapping
  │                                 │                          └──▶ ING-6 row validation/quarantine
  │                                 │                                   └──▶ ING-7 IngestionJob counters/status
  │                                 │                                            └──▶ ING-8 call Adam import interface
  └── ING-3 and ING-1 are parallelizable after Phase 0 sign-off + tenant/roles/error foundations
```

---

## ING-0 — Parent issue

**Title:** `[ING] Parent: Data Sources, Ingestion & File Upload`

**Body:**

- **Owner:** Abdo
- **Mission (PDF p. 7):** Own file-based review ingestion from upload session through validation, mapping and hand-off to review processing.
- **Package:** `com.example.reviewsensebackend.ingestion` (layout fixed by PDF pp. 7–8: `controller`, `service`, `repository`, `entity`, `dto/request`, `dto/response`, `mapper`, `storage/minio`, `parser/csv`, `parser/xlsx`, `validation`, `event`).
- **Entities/enums owned:** `DataSource`, `UploadedFile`, `ColumnMapping`, `IngestionJob`, `RejectedRow`, `SourceType`, `IngestionStatus` (+ proposed `TargetField`).
- **Endpoints (9):** `POST/GET /api/v1/sources`, `POST /api/v1/uploads`, `GET /api/v1/uploads/{fileId}`, `GET /api/v1/uploads/{fileId}/columns`, `PUT /api/v1/uploads/{fileId}/mapping`, `POST /api/v1/uploads/{fileId}/confirm`, `GET /api/v1/ingestion-jobs/{jobId}`, `GET /api/v1/ingestion-jobs/{jobId}/rejections`.
- **Contracts:** `docs/ingestion/phase-0/01-canonical-review-contract.md` … `04-decisions-and-signoff.md` (Phase 0 sign-off required first).
- **Child issues:** ING-1 … ING-8 (below).
- **Out of scope:** `ProcessingJob`/`ProcessingStatus`/`Review` persistence/AI (Adam); tenant/membership/auth implementation (Khalil/Omayma); integrations/billing (Hiba); analytics/notifications/audit (Nora); infra compose changes (separate infra PR).
- **Cross-module acceptance tests relevant to this module (PDF p.21):**
  - Tenant A user must never read Tenant B sources, uploads, ingestion jobs or rejections.
  - An invalid file row is reported with a reason and is not silently discarded.
  - Submitting/importing the same review twice creates no duplicate review.
  - All endpoints return consistent error responses and are documented in OpenAPI.
- **Hard rules:** never write to Adam's repositories — only `ReviewImportService`; ingestion job ≠ processing job; uploaded content is untrusted; formula-injection sanitization on exported spreadsheet content; enum values uppercase strings; no secrets in Git.

---

## ING-1 — `[ING] DataSource CRUD`

- **Owner:** Abdo · **Phase:** 2
- **Scope (in):** create a tenant-owned `DataSource`; list tenant sources with pagination; name uniqueness per tenant; validation of `name`, `type`, `description`.
- **Scope (out):** update/delete source endpoints (not part of the 9-endpoint v1 contract); `EXTERNAL` source creation via API (D-ING-17); file upload (ING-2).
- **API:** `POST /api/v1/sources` (OWNER, ANALYST) → `201 Created` + `Location`; `GET /api/v1/sources` (OWNER, ANALYST, MEMBER) → `200 OK` paged, order `createdAt DESC, id ASC`. Errors: `400`, `401`, `403`, `409 SOURCE_NAME_EXISTS`, `422 VALIDATION_ERROR`.
- **Data:** `data_source` entity/repository/table (`id`, `tenant_id`, `name`, `type`, `description`, `created_at`, `updated_at`); constraints `uk_data_source_tenant_name`, `ck_data_source_type (CSV, XLSX, EXTERNAL)`; index `(tenant_id, created_at DESC)`; migration `V??` per D-ING-10.
- **Security:** tenant resolved server-side (never from body); all queries include `tenant_id`; writes limited to OWNER/ANALYST; cross-tenant resources return 404.
- **Tests:**
  - Unit: DTO validation, mapper, service rules (trim, duplicate name, `type` restricted to `CSV`/`XLSX` in v1).
  - Repository/integration (PostgreSQL): unique `(tenant_id, name)` allows same name in two tenants; tenant-scoped listing.
  - API: 201/200/400/401/403/409/422; pagination envelope; Tenant A cannot see Tenant B sources.
  - OpenAPI: both endpoints documented with schemas and error responses.
- **Documentation:** OpenAPI annotations + `ingestion/README.md` section for sources.
- **Dependencies:** D-ING-07, 08, 09, 10, 16, 17 signed; EXT-01/02/03/04 available (or documented mocks for tests).
- **Acceptance criteria:**
  - [ ] `POST /api/v1/sources` creates a source for the active tenant only.
  - [ ] Same name in the same tenant → `409 SOURCE_NAME_EXISTS`; same name in another tenant → allowed.
  - [ ] `GET /api/v1/sources` returns only the active tenant's sources, paginated.
  - [ ] MEMBER cannot create (`403`); unauthenticated → `401`.
  - [ ] No client-supplied `tenantId` is accepted or trusted.
  - [ ] Migration + tests added; CI green; OpenAPI updated.

---

## ING-2 — `[ING] CSV upload and validation`

- **Owner:** Abdo · **Phase:** 2
- **Scope (in):** `POST /api/v1/uploads` for **CSV** (multipart `sourceId` + `file`); source ownership check; validate extension, MIME, size (≤ 10 MB), encoding (UTF-8 + optional BOM), empty/header-only file, malformed CSV; compute SHA-256 checksum; idempotent duplicate upload; parse header + ≤ 20 sample rows; normalize header names; store original bytes through `FileStoragePort`; persist `uploaded_file`.
- **Scope (out):** XLSX upload (Phase 3, `MALFORMED_XLSX`/`.xlsx`); column preview endpoint (ING-4); mapping (ING-5); ingestion job (ING-7); MinIO service in compose (infra PR).
- **API:** `POST /api/v1/uploads` (OWNER, ANALYST) → `201 Created` + `Location: /api/v1/uploads/{id}` + `UploadedFileResponse` (`status = PARSED`); duplicate `(tenant, source, checksum)` → `200 OK` + existing resource; errors `400 MISSING_MULTIPART_FIELD`, `401`, `403`, `404 SOURCE_NOT_FOUND`, `413 FILE_TOO_LARGE`, `415 UNSUPPORTED_FILE_TYPE`, `422 EMPTY_FILE | UNSUPPORTED_ENCODING | MALFORMED_CSV`.
- **Data:** `uploaded_file` table/entity/repository (`tenant_id`, `source_id` FK, `original_filename`, `object_key` unique, `mime_type`, `size_bytes > 0`, `checksum` = 64 hex, `encoding`, `delimiter`, `detected_columns JSONB`, `sample_rows JSONB`, `uploaded_by`, `uploaded_at`, timestamps); `uk_uploaded_file_tenant_source_checksum`; indexes `(tenant_id, source_id)`, `(tenant_id, created_at DESC)`. Object key: `tenants/{tenantId}/sources/{sourceId}/uploads/{fileId}/{sanitizedFilename}`.
- **Security:** OWNER/ANALYST only; source must belong to active tenant (else 404); uploaded bytes/cells untrusted; filename sanitized (no path traversal); no public object access; no secrets in logs; clean up stored object if DB insert fails.
- **Tests:**
  - Unit: header normalization (trim, blank → `column_{n}`, duplicates → `_2`, `_3`), delimiter detection (`,`, `;`, `\t`), RFC 4180 quoting, MIME/extension matrix, sample cap 20, checksum.
  - Integration (PostgreSQL + local storage adapter): row + object persisted; duplicate checksum returns existing 200 without new object; storage failure cleanup.
  - API: 401/403/404/413/415/422 cases; BOM accepted; invalid UTF-8 rejected; header-only file rejected; file from Tenant A cannot reference Tenant B source.
  - OpenAPI updated.
- **Documentation:** OpenAPI + README (limits, allowed MIME/extension, CSV dialect).
- **Dependencies:** ING-1, ING-3; D-ING-07, 08, 09, 10, 12, 13 signed; EXT-03, EXT-04.
- **Acceptance criteria:**
  - [ ] Valid CSV upload returns `201` with metadata and stored object under the tenant-scoped key.
  - [ ] Re-uploading identical bytes to the same source returns `200` with the existing file (no duplicate object/row).
  - [ ] Extension/MIME/size/encoding/empty/malformed checks return the documented status and error code.
  - [ ] Upload into another tenant's source returns `404`.
  - [ ] Header + ≤ 20 sample rows are persisted with normalized column names.
  - [ ] CI green; tests run against PostgreSQL for constraints; OpenAPI updated.

---

## ING-3 — `[ING] MinIO storage adapter`

- **Owner:** Abdo · **Phase:** 2
- **Scope (in):** `FileStoragePort` interface (put/get/delete, e.g. `put(tenantId, sourceId, fileId, filename, bytes, contentType)`, `get(objectKey)`, `delete(objectKey)`); **local filesystem adapter** for dev/tests; **MinIO adapter** in `ingestion/storage/minio`; tenant-scoped object-key builder + filename sanitizer; configuration via env placeholders; adapter contract tests.
- **Scope (out):** MinIO service in `docker-compose.yml` + `.env` (separate `ReviewSense-infrastructure` PR once D-ING-11 signed); object lifecycle/retention automation; presigned URLs (not exposed by API).
- **API:** internal only (no REST endpoint).
- **Data:** object key pattern `tenants/{tenantId}/sources/{sourceId}/uploads/{fileId}/{sanitizedFilename}`; bucket from `MINIO_BUCKET`; config placeholders only in `.env.example`: `MINIO_ENDPOINT`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`, `MINIO_BUCKET`, `MINIO_SECURE`; property `reviewsense.storage.type=local|minio`.
- **Security:** credentials only from environment/secret store — never committed; bucket not public; sanitizer strips path separators, `..`, control chars; keys always generated server-side (never from client filename alone).
- **Tests:**
  - Shared adapter contract test suite run against the local adapter (round-trip put/get/delete, overwrite, missing key, tenant-scoped key generation, path traversal attempts).
  - MinIO adapter integration test where practical (compose MinIO when EXT-06 lands); otherwise adapter unit tests with mocked client.
  - Startup failure is explicit when `type=minio` and config is missing.
- **Documentation:** module README (configuration, adapter selection, key convention) + `.env.example` placeholders.
- **Dependencies:** D-ING-11 signed; EXT-06 for live MinIO integration test (not for local adapter).
- **Acceptance criteria:**
  - [ ] `FileStoragePort` + local adapter implemented and covered by contract tests.
  - [ ] MinIO adapter implemented under `ingestion/storage/minio`, selected by `reviewsense.storage.type=minio`.
  - [ ] Object keys are tenant-scoped and filename-sanitized (traversal attempts neutralized).
  - [ ] No secrets or credentials in git; `.env.example` contains placeholder names only.
  - [ ] CI green; README documents configuration and selection.

---

## ING-4 — `[ING] detected columns/sample preview`

- **Owner:** Abdo · **Phase:** 2 (CSV) / Phase 3 (XLSX parity)
- **Scope (in):** `GET /api/v1/uploads/{fileId}/columns` returning normalized columns (index, name, best-effort `inferredType`) and stored sample rows (≤ 20) with `sampleRowCount`, `sampleLimit`, `truncated`; header normalization deterministic and documented; reads `uploaded_file.detected_columns` / `sample_rows` (no re-parse, no storage access).
- **Scope (out):** mapping (ING-5); re-parsing the stored file; client rendering.
- **API:** `GET /api/v1/uploads/{fileId}/columns` (OWNER, ANALYST, MEMBER) → `200 OK` `DetectedColumnsResponse`; `404 UPLOAD_NOT_FOUND` (tenant-scoped); `401`, `403`.
- **Data:** uses `uploaded_file.detected_columns JSONB` and `sample_rows JSONB`; no new table/column; JSON shapes as in contract §2.
- **Security:** tenant-scoped read (Tenant A gets 404 for Tenant B file); cell values returned as plain strings only (no HTML); no storage credentials exposed.
- **Tests:**
  - Unit: header normalization edge cases (leading/trailing spaces, blank header, duplicate headers, unicode names); inferred type hints (`INTEGER`, `NUMBER`, `DATE`, `DATETIME`, `BOOLEAN`, `STRING`, `UNKNOWN`).
  - API: sample cap 20 + `truncated` true/false; header-only file never reaches this endpoint (rejected at upload); `404` for unknown/other-tenant file.
- **Documentation:** OpenAPI schema + example.
- **Dependencies:** ING-2; D-ING-07, 09 signed.
- **Acceptance criteria:**
  - [ ] Endpoint returns normalized columns + up to 20 sample rows + truncation flag.
  - [ ] Response shape matches `03-ingestion-api-contract.md` §2/§3.5.
  - [ ] Cross-tenant access returns `404`.
  - [ ] Tests + OpenAPI updated; CI green.

---

## ING-5 — `[ING] column mapping`

- **Owner:** Abdo · **Phase:** 2
- **Scope (in):** `PUT /api/v1/uploads/{fileId}/mapping`; validate mapping against detected columns and `TargetField` enum; enforce `REVIEW_TEXT` required; replace mapping atomically; lock mapping once an ingestion job exists and is not `FAILED` (`409 MAPPING_LOCKED`); return saved mapping.
- **Scope (out):** automatic mapping suggestions (not required by PDF); editing mapping during/after successful ingestion; job execution.
- **API:** `PUT /api/v1/uploads/{fileId}/mapping` (OWNER, ANALYST) → `200 OK` `ColumnMappingResponse`; errors `400`, `401`, `403`, `404 UPLOAD_NOT_FOUND`, `409 MAPPING_LOCKED`, `422 COLUMN_NOT_FOUND | INVALID_TARGET_FIELD | DUPLICATE_TARGET_FIELD | COLUMN_ALREADY_MAPPED | REVIEW_TEXT_REQUIRED`.
- **Data:** `column_mapping` entity/repository/table (`tenant_id`, `uploaded_file_id` FK cascade, `source_column`, `target_field` CHECK, `required`, timestamps); `uk_column_mapping_file_column`, `uk_column_mapping_file_target`; index `(tenant_id, uploaded_file_id)`; `required=true` only for `REVIEW_TEXT`.
- **Security:** OWNER/ANALYST only; upload must belong to active tenant; mapping never accepts arbitrary column names not present in the file.
- **Tests:**
  - Unit: every validation rule; atomic replace (old mappings removed); `required` derivation.
  - Integration (PostgreSQL): unique constraints; cascade delete of mappings with file.
  - API: all 422 error codes; `409 MAPPING_LOCKED` when job exists in non-`FAILED` state; mapping editable again when job is `FAILED` (coordinate with ING-7); cross-tenant 404; MEMBER → 403.
- **Documentation:** OpenAPI + README mapping example.
- **Dependencies:** ING-4; D-ING-07, 08, 09, 10, 14 signed; lock tests integrated with ING-7.
- **Acceptance criteria:**
  - [ ] Valid mapping replaces previous mapping atomically and returns `ColumnMappingResponse`.
  - [ ] Missing `REVIEW_TEXT`, unknown column, invalid/duplicate target, duplicate source column are rejected with the documented `422` codes.
  - [ ] Mapping is locked (`409 MAPPING_LOCKED`) once ingestion has started/completed.
  - [ ] Cross-tenant file → `404`; MEMBER → `403`.
  - [ ] Migration + tests + OpenAPI updated; CI green.

---

## ING-6 — `[ING] row validation/quarantine`

- **Owner:** Abdo · **Phase:** 2 (CSV) / Phase 3 (XLSX completion)
- **Scope (in):** row-level validation of mapped cells; closed reason-code list (`EMPTY_TEXT`, `TEXT_TOO_LONG`, `INVALID_RATING`, `INVALID_REVIEW_DATE`, `INVALID_LANGUAGE`, `EXTERNAL_ID_TOO_LONG`, `ROW_FIELD_COUNT_MISMATCH`, `UNKNOWN_ROW_ERROR`); row numbering (header = row 1, first data row = 2); persist `rejected_row` (raw row truncated to 500 chars); `GET /api/v1/ingestion-jobs/{jobId}/rejections` (paged, optional `reasonCode` filter); formula-injection export sanitizer utility; defensive handling of untrusted cell content. XLSX parity completed in Phase 3.
- **Scope (out):** Adam's persistence/dedup; job lifecycle/counters (ING-7); AI/processing.
- **API:** `GET /api/v1/ingestion-jobs/{jobId}/rejections` (OWNER, ANALYST, MEMBER) → `200 OK` `PageResponse<RejectedRowResponse>`, order `rowNumber ASC, id ASC`; errors `400` (bad pagination/`reasonCode`), `401`, `403`, `404 INGESTION_JOB_NOT_FOUND`. (Persistence of rejected rows is exercised through ingestion in ING-7/ING-8.)
- **Data:** `rejected_row` entity/repository/table (`tenant_id`, `ingestion_job_id` FK cascade, `row_number >= 1`, `reason_code`, `reason_message`, `raw_row TEXT`, `created_at`); indexes `(tenant_id, ingestion_job_id)`, `(ingestion_job_id, row_number)`.
- **Security:** tenant-scoped read; `rawRow` truncated to 500 chars; never interpreted as HTML/formula; any generated CSV/XLSX export neutralizes cells starting with `=`, `+`, `-`, `@`, tab, CR.
- **Tests:**
  - Unit: each reason code boundary (`rating` 0/1/5/6/`5.0`/`five`/blank; date invalid; language `EN`/`en`/`english`; text blank/10,000/10,001; external id 255/256; CSV field count mismatch); first-blocking-reason behavior; raw row truncation; row number formula (`batchOffset + inputIndex + 2`); export sanitizer for formula-prefixed cells.
  - Integration/API: rejected row persists and is retrievable with reason (`invalid row reported with reason, never silently discarded`); filter + pagination; cross-tenant job → 404.
- **Documentation:** README reason-code table + OpenAPI for rejections endpoint.
- **Dependencies:** ING-5; D-ING-04, 05, 15, 18 and canonical contract (D-ING-01..03, 06) signed.
- **Acceptance criteria:**
  - [ ] Every invalid row produces a persisted `rejected_row` with row number, reason code and message (no silent discard).
  - [ ] Valid rows pass validation per the mapping rules and become canonical records.
  - [ ] Rejections endpoint returns the paged report with optional `reasonCode` filter.
  - [ ] Untrusted content is handled safely; export sanitizer neutralizes formula prefixes in tests.
  - [ ] Tests + migration + OpenAPI updated; CI green.

---

## ING-7 — `[ING] IngestionJob counters/status`

- **Owner:** Abdo · **Phase:** 2
- **Scope (in):** `POST /api/v1/uploads/{fileId}/confirm` and `GET /api/v1/ingestion-jobs/{jobId}`; `IngestionStatus` state machine (`PENDING → VALIDATING → PROCESSING → COMPLETED | PARTIALLY_COMPLETED | FAILED`, `VALIDATING → FAILED`, retry `FAILED → PENDING`); counters `received/accepted/rejected/duplicate`; invariant `received = accepted + rejected + duplicate` on success states; idempotent confirm (same job for repeated calls); retry after `FAILED` reuses the same job row (resets counters, deletes old `rejected_row`s); per-file serialization (row lock + `uk_ingestion_job_uploaded_file`); derived `UploadedFileResponse.status` and `latestJobId`; orchestration that calls the import adapter from ING-8.
- **Scope (out):** `ProcessingJob`/`ProcessingStatus` (Adam); AI processing; changing Adam's import logic.
- **API:** `POST /api/v1/uploads/{fileId}/confirm` (OWNER, ANALYST) → `202 Accepted` when created/retried, `200 OK` when returning existing non-failed job; `Location: /api/v1/ingestion-jobs/{jobId}`; errors `401`, `403`, `404 UPLOAD_NOT_FOUND`, `422 MAPPING_REQUIRED`; processing failures are reflected on the job (`status=FAILED`, `errorCode`), not as HTTP 5xx once the job exists. `GET /api/v1/ingestion-jobs/{jobId}` (all roles) → `200 OK` `IngestionJobResponse`; `404 INGESTION_JOB_NOT_FOUND`.
- **Data:** `ingestion_job` entity/repository/table (`tenant_id`, `source_id`, `uploaded_file_id` UNIQUE nullable, `status` CHECK, counters ≥ 0 default 0, `error_code`, `error_message`, `started_at`, `completed_at`, timestamps); indexes `(tenant_id, source_id)`, `(tenant_id, status)`, `(tenant_id, created_at DESC)`; `error_code` list per `02-ingestion-data-model.md` §5.2.
- **Security:** tenant-scoped job access; confirm only OWNER/ANALYST; derived file status never leaks cross-tenant; job `errorMessage` contains no stack traces/secrets.
- **Tests:**
  - Unit: state machine transition table; completion classification (`rejected == 0` → `COMPLETED` even with duplicates; `accepted > 0 && rejected > 0` → `PARTIALLY_COMPLETED`; `accepted == 0 && rejected > 0` or exception → `FAILED`); invariant check; retry reset.
  - Integration/API: repeated confirm returns same `jobId` and never triggers a second import; concurrent confirms serialize to one job; retry after `FAILED` deletes old rejected rows and reprocesses; `COMPLETED` confirm never calls import again; mapping locked while non-failed; header-only/empty file → `FAILED EMPTY_FILE`; cross-tenant job/upload → `404`; MEMBER confirm → `403`.
- **Documentation:** OpenAPI for confirm/get-job + README state machine + derived status table.
- **Dependencies:** ING-5, ING-6, ING-8 adapter boundary; D-ING-07, 08, 09, 10, 14, 18 signed; EXT-03, EXT-04.
- **Acceptance criteria:**
  - [ ] First confirm creates the job (`202`); repeated confirm returns the same job (`200` existing) without creating a second job or calling import again.
  - [ ] `FAILED` job retries in place with the same `jobId`, reset counters and cleared old rejections.
  - [ ] Status transitions and counter invariant match `02-ingestion-data-model.md` §4 and are covered by tests.
  - [ ] `GET /ingestion-jobs/{jobId}` returns full status + counters; cross-tenant → `404`.
  - [ ] Migration + tests + OpenAPI + README updated; CI green.

---

## ING-8 — `[ING] call Adam import interface`

- **Owner:** Abdo · **Phase:** 2
- **Scope (in):** ingestion-side adapter that builds canonical v1 records (`eventId`, `externalReviewId`, `reviewText`, `rating`, `reviewDate`, `language`, `ingestedAt`, `schemaVersion="1"`) and calls `ReviewImportService.importReviews(tenantId, sourceId, List<CanonicalReviewDto>)` in batches of ≤ 500; maps `ImportResult` (`acceptedCount`, `duplicateCount`, `rejectedCount`, `rejectedItems`) into job counters and `rejected_row`s; maps `inputIndex` to `rowNumber = batchOffset + inputIndex + 2`; handles exceptions → `FAILED` with `errorCode = IMPORT_FAILED`; ensures retry/re-confirm never duplicates reviews.
- **Scope (out):** any edit to `ReviewRepository`/`ReviewAnalysisRepository` or `review` tables; Adam's dedup/persistence/AI processing; changing `CanonicalReviewDto` (Adam's PR, EXT-07).
- **API:** internal integration (no new endpoint); exercised through `POST /api/v1/uploads/{fileId}/confirm` + `GET /api/v1/ingestion-jobs/{jobId}` + `/rejections`.
- **Data:** uses only `IngestionJob`, `RejectedRow`, `UploadedFile`, `ColumnMapping` tables + `ReviewImportService` interface; must not import or call `ReviewRepository`/`ReviewAnalysisRepository`; no cross-module FK writes.
- **Security:** tenant/source ids passed from verified server-side context only; batches are tenant-scoped; no review text/PII in logs; canonical records validated before call.
- **Tests:**
  - Contract test: canonical v1 field names/nullability/format (`schemaVersion="1"`, UTC-truncated `reviewDate`, trimmed `externalReviewId`, etc.).
  - Unit with fake/mock `ReviewImportService`: chunking (e.g. 1,001 rows → 500 + 500 + 1, ordered), counter aggregation, `RejectedItem` → `rejected_row` mapping across batches, `EMPTY_TEXT` mapping, exception → `FAILED`/`IMPORT_FAILED`.
  - Integration with real `ReviewService` (test profile): duplicates counted as `duplicateCount` and not inserted twice; rejected items persisted; re-confirm after `COMPLETED` does not call import again; retry after mid-run failure yields duplicates (not duplicate reviews) thanks to Adam's dedup.
- **Documentation:** README integration notes (contract link, batching, error mapping); contract tests documented.
- **Dependencies:** D-ING-01..06 signed + EXT-07 merged in `ReviewSense-backend`; ING-6, ING-7; EXT-04.
- **Acceptance criteria:**
  - [ ] Ingestion calls only `ReviewImportService.importReviews(...)` — no direct access to Adam's repositories (grep/review check).
  - [ ] Batches never exceed 500 records; ordering and row-number mapping are preserved across batches.
  - [ ] Accepted/duplicate/rejected counts and rejected rows match `ImportResult`; `received = accepted + rejected + duplicate` on success states.
  - [ ] Import failure marks the job `FAILED` (`IMPORT_FAILED`) and a later confirm retries without creating duplicate reviews.
  - [ ] Contract test for canonical v1 exists; tests + README updated; CI green.
