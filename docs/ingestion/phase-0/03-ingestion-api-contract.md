# 03 — Ingestion API Contract (Proposal)

**Status:** PROPOSED — needs sign-off from **Khalil** (error envelope, pagination, tenant context), **Omayma** (roles / active workspace), **team** (limits, idempotence status codes)
**Related decisions:** D-ING-07, D-ING-08, D-ING-09, D-ING-12, D-ING-13, D-ING-14, D-ING-15
**References:** PDF p. 7 (9 endpoints), p. 19 (active tenant context, no client-supplied tenantId), p. 21 (consistent error responses, OpenAPI, acceptance tests)
**Base path:** `/api/v1`

---

## 1. Conventions

- **Auth:** `Authorization: Bearer <accessToken>` on every endpoint (Spring Security, Khalil). Missing/invalid → `401 UNAUTHORIZED`.
- **Tenant context (D-ING-07):** resolved **server-side** from the authenticated user + verified active tenant membership (Khalil + Omayma). Endpoints never accept `tenantId` in body/query. A resource that exists only for another tenant is reported as `404` (no existence leak), never `403`.
- **Roles (D-ING-08 proposal):**

| Action | OWNER | ANALYST | MEMBER | Endpoints |
|---|---|---|---|---|
| Create data source | yes | yes | no | `POST /sources` |
| Upload file | yes | yes | no | `POST /uploads` |
| Save column mapping | yes | yes | no | `PUT /uploads/{fileId}/mapping` |
| Confirm / retry ingestion | yes | yes | no | `POST /uploads/{fileId}/confirm` |
| Read sources, uploads, preview, jobs, rejections | yes | yes | yes | all `GET` endpoints |

  Insufficient role → `403 FORBIDDEN`. `GlobalRole.SUPER_ADMIN` does not bypass tenant membership unless Omayma/Khalil define it explicitly.
- **Formats:** JSON `application/json` except `POST /uploads` (`multipart/form-data`). UTF-8. IDs are UUID strings. Timestamps are ISO-8601 UTC (`2026-12-20T14:05:11Z`). Enum values are uppercase strings.
- **Pagination (D-ING-09 proposal):**

  Request query params: `page` (0-based, default `0`), `size` (default `20`, max `100`).
  Response envelope:
  ```json
  {
    "content": [],
    "page": 0,
    "size": 20,
    "totalElements": 0,
    "totalPages": 0
  }
  ```
- **Error envelope (D-ING-09 proposal, to be aligned with Khalil's global handler):**
  ```json
  {
    "timestamp": "2026-12-20T14:05:11Z",
    "status": 422,
    "errorCode": "COLUMN_NOT_FOUND",
    "message": "Column mapping is invalid",
    "path": "/api/v1/uploads/7c9e6679-7425-40de-944b-e07fc1f90ae7/mapping",
    "fieldErrors": [
      {
        "field": "mappings[2].sourceColumn",
        "code": "COLUMN_NOT_FOUND",
        "message": "Column 'foo' does not exist in the uploaded file"
      }
    ]
  }
  ```
  `fieldErrors` is `[]` when not applicable. No stack traces, SQL, object keys or internal details in `message`. If Khalil's team-wide envelope differs, adopt his shape here and in OpenAPI **before** implementation.
- **Error codes used by this module:**

| HTTP | `errorCode` | When |
|---|---|---|
| 400 | `VALIDATION_ERROR`, `MALFORMED_REQUEST`, `MISSING_MULTIPART_FIELD` | Bean-validation / malformed payload / missing multipart part |
| 401 | `UNAUTHORIZED` | Missing or invalid JWT |
| 403 | `FORBIDDEN` | Authenticated but role not allowed |
| 404 | `SOURCE_NOT_FOUND`, `UPLOAD_NOT_FOUND`, `INGESTION_JOB_NOT_FOUND` | Not found **within the active tenant** (or belongs to another tenant) |
| 409 | `SOURCE_NAME_EXISTS`, `MAPPING_LOCKED` | Unique-name conflict / mapping edit while ingestion is locked |
| 413 | `FILE_TOO_LARGE` | Upload exceeds max file size |
| 415 | `UNSUPPORTED_FILE_TYPE` | Extension/MIME not allowed |
| 422 | `EMPTY_FILE`, `UNSUPPORTED_ENCODING`, `MALFORMED_CSV`, `MALFORMED_XLSX`, `COLUMN_NOT_FOUND`, `INVALID_TARGET_FIELD`, `DUPLICATE_TARGET_FIELD`, `COLUMN_ALREADY_MAPPED`, `REVIEW_TEXT_REQUIRED`, `MAPPING_REQUIRED` | Semantically invalid, unprocessable input |
| 500 | `INTERNAL_ERROR` | Unexpected server error (job creation/persistence failures only) |

---

## 2. Shared response DTOs (proposal)

### `DataSourceResponse`
```json
{
  "id": "b1e4c8a2-3f41-4a6e-9d7a-2c9f0e5b6a11",
  "name": "Google reviews export",
  "type": "CSV",
  "description": "Monthly CSV export",
  "createdAt": "2026-12-20T14:05:11Z",
  "updatedAt": "2026-12-20T14:05:11Z"
}
```

### `UploadedFileResponse`
```json
{
  "id": "e6c1a8d0-5b7c-4c2d-8f1e-9a0b3c4d5e6f",
  "sourceId": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
  "originalFilename": "reviews-2026-11.csv",
  "mimeType": "text/csv",
  "sizeBytes": 24831,
  "checksum": "9f2c3a...64-hex-chars",
  "encoding": "UTF-8",
  "delimiter": ",",
  "status": "PARSED",
  "uploadedAt": "2026-12-20T14:05:11Z",
  "latestJobId": null,
  "createdAt": "2026-12-20T14:05:11Z",
  "updatedAt": "2026-12-20T14:05:11Z"
}
```
`status` is derived, never persisted: `PARSED` → `MAPPED` → `INGESTING` → `INGESTED`, or `FAILED` (rules in `02-ingestion-data-model.md` §3.2). `latestJobId` is `null` until confirm.

### `DetectedColumnsResponse`
```json
{
  "fileId": "e6c1a8d0-5b7c-4c2d-8f1e-9a0b3c4d5e6f",
  "encoding": "UTF-8",
  "delimiter": ",",
  "columns": [
    { "index": 0, "name": "review_text", "inferredType": "STRING" },
    { "index": 1, "name": "rating", "inferredType": "INTEGER" },
    { "index": 2, "name": "review_date", "inferredType": "DATE" },
    { "index": 3, "name": "external_id", "inferredType": "STRING" },
    { "index": 4, "name": "language", "inferredType": "STRING" }
  ],
  "sampleRows": [
    ["Great product", "5", "2026-11-30", "rev-1001", "en"],
    ["Slow shipping", "2", "2026-11-28", "rev-1002", "en"]
  ],
  "sampleRowCount": 2,
  "sampleLimit": 20,
  "truncated": false
}
```
`inferredType` ∈ `STRING`, `INTEGER`, `NUMBER`, `DATE`, `DATETIME`, `BOOLEAN`, `UNKNOWN` (best-effort hint from sample rows only — not validation). Cell values are raw strings treated as untrusted text (never HTML); `truncated = true` when the file has more than `sampleLimit` data rows.

### `ColumnMappingResponse`
```json
{
  "fileId": "e6c1a8d0-5b7c-4c2d-8f1e-9a0b3c4d5e6f",
  "mappings": [
    { "sourceColumn": "review_text", "targetField": "REVIEW_TEXT", "required": true },
    { "sourceColumn": "rating", "targetField": "RATING", "required": false },
    { "sourceColumn": "review_date", "targetField": "REVIEW_DATE", "required": false },
    { "sourceColumn": "external_id", "targetField": "EXTERNAL_ID", "required": false },
    { "sourceColumn": "language", "targetField": "LANGUAGE", "required": false }
  ]
}
```

### `IngestionJobResponse`
```json
{
  "id": "c4a7e9d1-2b3c-4d5e-8f6a-7b8c9d0e1f20",
  "uploadedFileId": "e6c1a8d0-5b7c-4c2d-8f1e-9a0b3c4d5e6f",
  "sourceId": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
  "status": "PARTIALLY_COMPLETED",
  "receivedCount": 1000,
  "acceptedCount": 950,
  "rejectedCount": 30,
  "duplicateCount": 20,
  "errorCode": null,
  "errorMessage": null,
  "startedAt": "2026-12-20T14:05:11Z",
  "completedAt": "2026-12-20T14:05:14Z",
  "createdAt": "2026-12-20T14:05:11Z",
  "updatedAt": "2026-12-20T14:05:14Z"
}
```
Invariant at `COMPLETED` / `PARTIALLY_COMPLETED`: `receivedCount = acceptedCount + rejectedCount + duplicateCount` (example: 1000 = 950 + 30 + 20).

### `RejectedRowResponse`
```json
{
  "rowNumber": 17,
  "reasonCode": "INVALID_RATING",
  "reasonMessage": "rating must be an integer between 1 and 5",
  "rawRow": "Great product|5.0|2026-11-30|rev-1017|en",
  "createdAt": "2026-12-20T14:05:14Z"
}
```
`rowNumber` is the 1-based physical row in the source file (header = row 1, first data row = 2). `rawRow` is truncated to 500 chars and may be `null` depending on retention decision (D-ING-15).

---

## 3. Endpoint specifications

### 3.1 `POST /api/v1/sources` — Create data source
- **Roles:** OWNER, ANALYST.
- **Request:**
  ```json
  { "name": "Google reviews export", "type": "CSV", "description": "Monthly CSV export" }
  ```
- **Validation:** `name` required, trimmed, 1..150; `type` ∈ `CSV`, `XLSX` in v1 (`EXTERNAL` rejected with `VALIDATION_ERROR`; D-ING-17); `description` optional, trimmed, ≤ 500 (blank → `null`).
- **Behavior:** creates a source owned by the active tenant. Duplicate `(tenantId, name)` → `409 SOURCE_NAME_EXISTS`.
- **Response:** `201 Created`, `Location: /api/v1/sources/{id}`, body `DataSourceResponse`.
- **Errors:** `400`, `401`, `403`, `409 SOURCE_NAME_EXISTS`, `422 VALIDATION_ERROR`.

### 3.2 `GET /api/v1/sources` — List tenant sources
- **Roles:** OWNER, ANALYST, MEMBER.
- **Query:** `page`, `size` (pagination envelope). Order: `createdAt DESC, id ASC`.
- **Response:** `200 OK`, `PageResponse<DataSourceResponse>`.
- **Errors:** `400`, `401`, `403`.

### 3.3 `POST /api/v1/uploads` — Upload CSV/XLSX
- **Roles:** OWNER, ANALYST.
- **Request:** `multipart/form-data`:
  - `sourceId` (text, required, UUID) — the source must belong to the active tenant;
  - `file` (binary, required) — the uploaded file.
- **Limits and validation (D-ING-12 proposal):**
  - Max file size **10 MB** (`spring.servlet.multipart.max-file-size=10MB`, `max-request-size=11MB`); larger → `413 FILE_TOO_LARGE`.
  - **Phase 2: CSV only.** Extension `.csv` (case-insensitive) + MIME in `text/csv`, `text/plain`, `application/csv`. **Phase 3: XLSX** — extension `.xlsx`, MIME `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`; legacy `.xls` rejected. Wrong extension/MIME → `415 UNSUPPORTED_FILE_TYPE`.
  - Encoding UTF-8, optional UTF-8 BOM stripped; invalid UTF-8 → `422 UNSUPPORTED_ENCODING`.
  - Empty upload (0 bytes) or header-only/no data rows → `422 EMPTY_FILE`.
  - CSV dialect: RFC 4180 quoting; delimiter auto-detected from header line among `,`, `;`, `\t` (default `,`); CRLF/LF accepted; malformed quoting → `422 MALFORMED_CSV`. XLSX uses the first worksheet; `MALFORMED_XLSX` when unreadable.
  - Header row is required; header names normalized: trimmed, blank → `column_{index+1}`, duplicates → suffix `_2`, `_3`, ... left to right (see `02-ingestion-data-model.md` §3.2). `detected_columns` stores normalized names, 0-based `index`, and best-effort `inferredType`; `sample_rows` stores up to the first 20 data rows as raw strings.
  - `originalFilename`: strip directory components/control characters; stored for display only; max 255.
- **Behavior:**
  1. Resolve tenant from context; load `sourceId` tenant-scoped (else `404 SOURCE_NOT_FOUND`).
  2. Validate file; compute lowercase hex SHA-256 `checksum`; generate `fileId`.
  3. **Idempotent duplicate upload (D-ING-13):** if an `uploaded_file` already exists with `(tenantId, sourceId, checksum)`, return `200 OK` with the existing `UploadedFileResponse` (`Location: /api/v1/uploads/{existingId}`), storing nothing new.
  4. Store bytes through `FileStoragePort` under `tenants/{tenantId}/sources/{sourceId}/uploads/{fileId}/{sanitizedFilename}`; insert `uploaded_file` row. If the DB insert fails after storage, best-effort delete the stored object.
- **Response:** `201 Created`, `Location: /api/v1/uploads/{fileId}`, body `UploadedFileResponse` (`status = "PARSED"`), or `200 OK` for idempotent duplicate.
- **Errors:** `400 MISSING_MULTIPART_FIELD`/`VALIDATION_ERROR`, `401`, `403`, `404 SOURCE_NOT_FOUND`, `413 FILE_TOO_LARGE`, `415 UNSUPPORTED_FILE_TYPE`, `422 EMPTY_FILE` / `UNSUPPORTED_ENCODING` / `MALFORMED_CSV`.

### 3.4 `GET /api/v1/uploads/{fileId}` — File metadata/status
- **Roles:** OWNER, ANALYST, MEMBER.
- **Response:** `200 OK`, `UploadedFileResponse` (derived `status`, `latestJobId` when a job exists).
- **Errors:** `401`, `403`, `404 UPLOAD_NOT_FOUND` (also when the file belongs to another tenant).

### 3.5 `GET /api/v1/uploads/{fileId}/columns` — Detected columns/sample
- **Roles:** OWNER, ANALYST, MEMBER.
- **Behavior:** reads `detected_columns` + `sample_rows` stored at upload; no re-parse, no storage access.
- **Response:** `200 OK`, `DetectedColumnsResponse`.
- **Errors:** `401`, `403`, `404 UPLOAD_NOT_FOUND`.

### 3.6 `PUT /api/v1/uploads/{fileId}/mapping` — Save column mapping
- **Roles:** OWNER, ANALYST.
- **Request:**
  ```json
  {
    "mappings": [
      { "sourceColumn": "review_text", "targetField": "REVIEW_TEXT" },
      { "sourceColumn": "rating", "targetField": "RATING" },
      { "sourceColumn": "review_date", "targetField": "REVIEW_DATE" },
      { "sourceColumn": "external_id", "targetField": "EXTERNAL_ID" },
      { "sourceColumn": "language", "targetField": "LANGUAGE" }
    ]
  }
  ```
- **Validation rules:**
  - `mappings` required, non-empty.
  - `sourceColumn` must match a **normalized** detected column name (from §3.5); unknown → `422 COLUMN_NOT_FOUND`.
  - `targetField` ∈ `REVIEW_TEXT`, `RATING`, `REVIEW_DATE`, `EXTERNAL_ID`, `LANGUAGE` (uppercase); unknown → `422 INVALID_TARGET_FIELD`.
  - A `targetField` may appear at most once → `422 DUPLICATE_TARGET_FIELD`.
  - A `sourceColumn` may appear at most once → `422 COLUMN_ALREADY_MAPPED`.
  - `REVIEW_TEXT` is mandatory → `422 REVIEW_TEXT_REQUIRED`.
  - `required` in the response is `true` only for `REVIEW_TEXT`.
- **Behavior:** replaces the file's complete mapping atomically (delete + insert in one transaction). Allowed only while no ingestion job exists **or** the existing job is `FAILED`; otherwise `409 MAPPING_LOCKED`.
- **Response:** `200 OK`, `ColumnMappingResponse`.
- **Errors:** `400`, `401`, `403`, `404 UPLOAD_NOT_FOUND`, `409 MAPPING_LOCKED`, `422` codes above.

### 3.7 `POST /api/v1/uploads/{fileId}/confirm` — Validate mapping and start ingestion (idempotent)
- **Roles:** OWNER, ANALYST.
- **Request:** no body (empty `{}` tolerated).
- **Preconditions:** upload exists in tenant (`404 UPLOAD_NOT_FOUND`); mapping exists and includes `REVIEW_TEXT` (`422 MAPPING_REQUIRED`).
- **Behavior (D-ING-14):** serialized per uploaded file (row lock + `uk_ingestion_job_uploaded_file`).
  - No job yet → create job (`PENDING`), start processing → **`202 Accepted`**, `Location: /api/v1/ingestion-jobs/{jobId}`, body `IngestionJobResponse`.
  - Job exists with status `PENDING`/`VALIDATING`/`PROCESSING`/`COMPLETED`/`PARTIALLY_COMPLETED` → return current job unchanged → **`200 OK`**, `IngestionJobResponse`. No second job, no second import.
  - Job exists with status `FAILED` → retry **in place**: reset counters/timestamps, delete old rejected rows, status `PENDING`, start processing → **`202 Accepted`**, same `jobId`. (Adam's dedup protects against duplicate reviews for batches already imported before a mid-run failure.)
- **Sync vs async:** Phase 2 may execute processing within the request; a background worker may replace it later. The contract is identical: the job resource is the source of truth — clients poll `GET /api/v1/ingestion-jobs/{jobId}` until `status` ∈ `COMPLETED`, `PARTIALLY_COMPLETED`, `FAILED`. Once the job exists, processing failures are represented on the job (`status = FAILED`, `errorCode`), not as HTTP 5xx.
- **Errors:** `401`, `403`, `404 UPLOAD_NOT_FOUND`, `422 MAPPING_REQUIRED`; `500 INTERNAL_ERROR` only if the job cannot be created/persisted.

### 3.8 `GET /api/v1/ingestion-jobs/{jobId}` — Ingestion status and counts
- **Roles:** OWNER, ANALYST, MEMBER.
- **Response:** `200 OK`, `IngestionJobResponse`.
- **Errors:** `401`, `403`, `404 INGESTION_JOB_NOT_FOUND` (tenant-scoped).

### 3.9 `GET /api/v1/ingestion-jobs/{jobId}/rejections` — Rejected row report
- **Roles:** OWNER, ANALYST, MEMBER.
- **Query:** `page`, `size` (default 20, max 100); optional `reasonCode` filter (must be one of the closed list, else `400 VALIDATION_ERROR`). Order: `rowNumber ASC, id ASC`.
- **Response:** `200 OK`, `PageResponse<RejectedRowResponse>`.
  ```json
  {
    "content": [
      {
        "rowNumber": 17,
        "reasonCode": "INVALID_RATING",
        "reasonMessage": "rating must be an integer between 1 and 5",
        "rawRow": "Great product|5.0|2026-11-30|rev-1017|en",
        "createdAt": "2026-12-20T14:05:14Z"
      }
    ],
    "page": 0,
    "size": 20,
    "totalElements": 1,
    "totalPages": 1
  }
  ```
- **Errors:** `400`, `401`, `403`, `404 INGESTION_JOB_NOT_FOUND`.

---

## 4. Endpoint summary (PDF p. 7)

| Method | Endpoint | Purpose | Success | Idempotent |
|---|---|---|---|---|
| POST | `/api/v1/sources` | Create data source | 201 | no (409 on duplicate name) |
| GET | `/api/v1/sources` | List tenant sources | 200 | yes |
| POST | `/api/v1/uploads` | Upload CSV/XLSX | 201 (200 if same checksum already uploaded) | yes per `(tenant, source, checksum)` |
| GET | `/api/v1/uploads/{fileId}` | File metadata/status | 200 | yes |
| GET | `/api/v1/uploads/{fileId}/columns` | Detected columns/sample | 200 | yes |
| PUT | `/api/v1/uploads/{fileId}/mapping` | Save column mapping | 200 | yes (replace; locked after confirm) |
| POST | `/api/v1/uploads/{fileId}/confirm` | Validate mapping and start ingestion | 202 (new/retried) / 200 (existing job) | yes |
| GET | `/api/v1/ingestion-jobs/{jobId}` | Ingestion status and counts | 200 | yes |
| GET | `/api/v1/ingestion-jobs/{jobId}/rejections` | Rejected row report | 200 | yes |

---

## 5. Proposed configuration properties (Phase 2 implementation)

| Property | Proposed default | Purpose |
|---|---|---|
| `spring.servlet.multipart.max-file-size` | `10MB` | Container limit (→ 413) |
| `spring.servlet.multipart.max-request-size` | `11MB` | Allow multipart overhead |
| `reviewsense.ingestion.max-file-size` | `10MB` | Explicit application validation |
| `reviewsense.ingestion.sample-rows` | `20` | Preview sample cap |
| `reviewsense.ingestion.max-review-text-length` | `10000` | `TEXT_TOO_LONG` threshold |
| `reviewsense.ingestion.rating-min` / `rating-max` | `1` / `5` | Rating validation |
| `reviewsense.ingestion.import-batch-size` | `500` | Max records per `importReviews` call |
| `reviewsense.ingestion.allowed-extensions` | `csv` (Phase 2), `csv,xlsx` (Phase 3) | Feature switch for XLSX |
| `reviewsense.storage.type` | `local` (dev/test) / `minio` (prod) | `FileStoragePort` implementation |
| `MINIO_ENDPOINT`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`, `MINIO_BUCKET`, `MINIO_SECURE` | placeholders only in `.env.example` | No secrets in Git |

Downloaded file names are sanitized; uploaded bytes and cells are treated as untrusted data. Any server-generated CSV/spreadsheet export must neutralize cells starting with `=`, `+`, `-`, `@`, tab, or CR (prefix `'`).

---

## 6. Open points for sign-off

| ID | Question | Proposed default | Approver |
|---|---|---|---|
| D-ING-07 | How is the active tenant resolved server-side? | Authenticated user + verified active tenant from Khalil/Omayma contract; never from request body; cross-tenant IDs → 404 | Khalil, Omayma |
| D-ING-08 | Ingestion role matrix | Table in §1: OWNER + ANALYST write; MEMBER read-only | Khalil, Omayma |
| D-ING-09 | Team-wide error envelope + pagination | §1 envelopes; if Khalil's global handler differs, adopt his shape before Phase 2 | Khalil, team |
| D-ING-12 | Upload limits/types | 10 MB max; UTF-8 CSV in Phase 2; XLSX in Phase 3; MIME/extension lists in §3.3 | Team |
| D-ING-13 | Duplicate upload response | `200 OK` with existing resource (no second object/row) | Abdo, Adam |
| D-ING-14 | Confirm idempotence status codes | `202` when created/retried; `200` when returning an existing non-failed job; same `jobId` always | Team |
| D-ING-15 | `rawRow` exposure / retention | Truncated to 500 chars; may be removed/null after retention window (policy TBD) | Team, Omayma |
