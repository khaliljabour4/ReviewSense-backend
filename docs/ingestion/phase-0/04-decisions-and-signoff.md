# 04 — Phase 0 Decision Register & Sign-off

**Status:** OPEN — all decisions below are proposals awaiting sign-off
**How to use:** each decision has a proposed default, an approver and the impact if the default is changed. Approvers either **approve** the default or comment with an amendment. Update the sign-off log at the end (Status → `SIGNED`/`AMENDED` + date + initials) when done.

**Legend:** Status ∈ `PROPOSED` · `SIGNED` · `AMENDED` · `DEFERRED (owner, date)`

---

## 1. Ingestion decisions (Abdo's module)

| ID | Decision | Proposed default | Approver(s) | Impact if changed | Status |
|---|---|---|---|---|---|
| D-ING-01 | Canonical review external id field name | `externalReviewId` in JSON + `CanonicalReviewDto`; DB column `review.external_id` unchanged | Adam, Hiba, Abdo | Rename touches DTO + `ReviewService` accessor + contract tests + Hiba mapping; do **before** Phase 2 code | PROPOSED |
| D-ING-02 | Add `eventId`, `ingestedAt`, `schemaVersion` to `CanonicalReviewDto` | Yes. Producer generates `eventId` (UUID v4) and `ingestedAt` (UTC clock); `schemaVersion = "1"` | Adam, Hiba, Abdo | Needed to satisfy PDF p.19; omitting requires documented exception in sign-off | PROPOSED |
| D-ING-03 | `tenantId`/`sourceId` placement | Java: keep method args of `ReviewImportService.importReviews(tenantId, sourceId, list)`. JSON event: envelope fields. Never inside client payload as authority | Adam, Hiba, Abdo | Option B duplicates fields in DTO + larger diff in Adam's service | PROPOSED |
| D-ING-04 | Canonical field limits/formats | `reviewText` non-blank ≤ 10,000 chars; `rating` integer 1..5 or null; `language` lowercase ISO 639-1 (≤ 16) or null; `reviewDate` ISO-8601 → UTC truncated to seconds or null; `externalReviewId` trimmed ≤ 255, blank → null | Adam, Hiba, Abdo | Stricter/looser limits change CSV/XLSX validation reason codes + contract tests | PROPOSED |
| D-ING-05 | Max records per `importReviews` call | 500; ingestion chunks larger files in order | Adam, Abdo | Smaller batch = more calls; larger = more memory/long transactions | PROPOSED |
| D-ING-06 | Dedup/identity rules v1 | Freeze current algorithm: blank text → rejected `EMPTY_TEXT`; hash = SHA-256(`text.trim().toLowerCase()` + `"|"` + (`reviewDate.toString()` or `"null"`) + `"|"` + `sourceId`); external id present → unique `(tenant, source, external_id)`, else unique `(tenant, source, content_hash)`. Fix edge: make content-hash unique **partial** (`WHERE external_id IS NULL`) + `Locale.ROOT` | Adam, Hiba, Abdo | Changing hash breaks existing data/dedup; edge fix needs a small Adam migration | PROPOSED |
| D-ING-07 | Active tenant context resolution | Server-side from authenticated user + verified active tenant/membership contract (Khalil + Omayma); endpoints never read `tenantId` from request; cross-tenant IDs return `404` | Khalil, Omayma | All 9 endpoints and all repository queries depend on this; must be settled before Phase 2 controllers | PROPOSED |
| D-ING-08 | Ingestion role matrix | OWNER + ANALYST: create source, upload, save mapping, confirm/retry. OWNER + ANALYST + MEMBER: all GETs. `MEMBER` read-only. `SUPER_ADMIN` has no implicit tenant access | Khalil, Omayma | Only annotations/tests change if adjusted; contract §1 table updated | PROPOSED |
| D-ING-09 | Team-wide error envelope + pagination | Error `{timestamp, status, errorCode, message, path, fieldErrors[]}`; page `{content, page, size, totalElements, totalPages}`; `page` 0-based, `size` default 20 max 100 | Khalil, team | If Khalil's global handler differs, his shape wins; update `03-ingestion-api-contract.md` + issues before implementation | PROPOSED |
| D-ING-10 | Flyway adoption, migration range, tenant FK | Add Flyway to `pom.xml`; agree baseline handling for dev DB (existing `V3__reviews_processing.sql` without V1/V2); allocate ingestion version (placeholder `V10__ingestion_schema.sql`); add `tenant_id` FKs in a follow-up migration after Omayma's `tenants` table exists | Team (lead/Khalil/Adam), Omayma | Draft SQL cannot be applied/moved to `db/migration` until allocated; prod fails `ddl-auto=validate` without Flyway | PROPOSED |
| D-ING-11 | File storage: port, adapters, MinIO timing | Define `FileStoragePort` in Phase 2; local filesystem adapter for dev/tests; MinIO adapter under `ingestion/storage/minio` with tenant-scoped keys `tenants/{tenantId}/sources/{sourceId}/uploads/{fileId}/{sanitizedFilename}`; add MinIO service to compose when team schedules it (PDF p.23: "PostgreSQL first; MinIO/FastAPI next") | Team, infra | If MinIO is required in Phase 2, compose service + env must land first; if deferred, local adapter keeps dev/tests unblocked | PROPOSED |
| D-ING-12 | Upload limits and formats | Max 10 MB; UTF-8 (optional BOM); CSV only in Phase 2 (`.csv`; MIME `text/csv`, `text/plain`, `application/csv`), XLSX in Phase 3 (`.xlsx`); reject `.xls`; samples 20 rows | Team | Limits drive multipart config, error tests, UI copy | PROPOSED |
| D-ING-13 | Duplicate upload policy | `UNIQUE (tenant_id, source_id, checksum)`; repeat upload returns `200 OK` with existing `UploadedFileResponse` (no new object/row); same bytes in another source allowed | Abdo, Adam | Dropping constraint means every upload creates a new row/object; more storage + user confusion | PROPOSED |
| D-ING-14 | Job-per-file, retry and confirm idempotence | One `ingestion_job` per uploaded file (`UNIQUE uploaded_file_id`); repeated `confirm` returns same job (`200` existing non-failed, `202` created/retried); `FAILED` retried in place (counters + rejected rows reset); mapping editable only before first job or when `FAILED` | Team, Adam | Allow multiple jobs per file requires partial unique index + idempotency key; more complex API | PROPOSED |
| D-ING-15 | Retention, deletion, `raw_row` | Keep `raw_row` truncated to 500 chars for troubleshooting; deletion of an upload/source removes storage object + DB rows via cascades; tenant offboarding deletes all `tenants/{tenantId}/` objects; no auto-expiry in MVP; assess Law 09-08 / CNDP | Team, Omayma | If `raw_row` rejected, remove column/field from API; retention window adds a scheduled cleanup job | PROPOSED |
| D-ING-16 | Source naming | `name` unique per tenant (`UNIQUE (tenant_id, name)`), trimmed, 1..150; duplicate → `409 SOURCE_NAME_EXISTS` | Abdo | Dropping uniqueness removes 409 test; updates `data_source` DDL | PROPOSED |
| D-ING-17 | `SourceType.EXTERNAL` ownership | Enum keeps `EXTERNAL`; ingestion v1 API creates only `CSV`/`XLSX`; any `EXTERNAL` sources coordinated with Hiba (webhooks use `sourceId` from their own flow) | Hiba, Adam | If Hiba needs EXTERNAL sources via `POST /sources`, DTO/validation change; still no file ingestion for them | PROPOSED |
| D-ING-18 | `IngestionStatus` transitions and `PARTIALLY_COMPLETED` rule | Transitions in `02-ingestion-data-model.md` §4: `PENDING → VALIDATING → PROCESSING → COMPLETED` (`rejectedCount == 0`) or `PARTIALLY_COMPLETED` (`acceptedCount > 0 && rejectedCount > 0`) or `FAILED`; `VALIDATING → FAILED`; `FAILED → PENDING` on retry; terminal: `COMPLETED`, `PARTIALLY_COMPLETED` | Team, Adam | Shared enum decision (PDF p.19); Adam's `ProcessingStatus` stays separate | PROPOSED |

---

## 2. External dependencies (not owned by Abdo — tracked here because they block Phase 2)

| ID | Dependency | Owner(s) | Needed for | Status |
|---|---|---|---|---|
| EXT-01 | `Tenant` entity + `tenants` table (name, PK, unique `slug`) — currently `Tenant.java` is an empty stub and no `tenants` table exists | Omayma | Tenant FK follow-up migration (D-ING-10), end-to-end tests "create isolated workspace → upload CSV" | OPEN |
| EXT-02 | `Membership(user_id, tenant_id, role)` — currently `memberships` has only `id` + `user_id` | Omayma | Active tenant verification, role checks (D-ING-07/08) | OPEN |
| EXT-03 | Active tenant authorization contract (JWT/session claim or resolved workspace) exposed to all modules by security layer | Khalil + Omayma | All 9 endpoints (D-ING-07) | OPEN |
| EXT-04 | Global exception handler + team API error format (`@RestControllerAdvice`) — currently none; `RuntimeException` → 500 | Khalil | Consistent errors (D-ING-09), acceptance test PDF p.21 | OPEN |
| EXT-05 | Flyway dependency + baseline decision + shared migration version register | Team lead / Khalil / Adam | D-ING-10 | OPEN |
| EXT-06 | MinIO service in `docker-compose.yml` (infra repo) + `.env.example`; commit pending infra local changes | Team / infra | D-ING-11; PDF p.20 backup/retention policy | OPEN |
| EXT-07 | `CanonicalReviewDto` update + partial content-hash unique index + `Locale.ROOT` in `ReviewService` | Adam | D-ING-01..06; bulk import edge fix | OPEN |

> PDF p.23 team sign-off decisions mapped here: canonical review schema + duplicate rules → D-ING-01..06; exact global vs tenant roles → D-ING-08 + EXT-02/03; MVP infrastructure ("PostgreSQL first; MinIO/FastAPI next") → D-ING-11 + EXT-06; retention/deletion policy → D-ING-15; API contract ownership / migration register / PR approval → D-ING-09, D-ING-10, EXT-04, EXT-05.

---

## 3. Sign-off procedure

1. Each approver reviews the referenced document sections (`01`–`03`) and replies **APPROVED** or **AMEND** + exact change.
2. For an amendment: update the affected doc(s) + this table (`Status = AMENDED`, new default) in the same PR, then re-request approval.
3. Record the outcome in the sign-off log below (GitHub PR review approval is also acceptable evidence; paste the PR link in Notes).
4. **Minimum Phase 0 exit for Abdo:** D-ING-01..10 resolved (signed or explicitly deferred with owner + date); D-ING-11..18 signed or deferred; 8 issues created from `05-github-issues.md`.
5. **Hard blockers before any Phase 2 code:** D-ING-01..06 (canonical contract), D-ING-07/08 (tenant + roles), D-ING-09 (error envelope), D-ING-10 (Flyway/migration number), D-ING-18 (state machine).

---

## 4. Sign-off log

| Approver | Decisions owned | Outcome (`APPROVED` / `AMEND` / `DEFERRED`) | Date | Notes / PR link |
|---|---|---|---|---|
| Adam (Reviews/processing) | D-ING-01..06, 14, 17, 18; EXT-07 | | | |
| Hiba (Integrations) | D-ING-01..06, 17 | | | |
| Khalil (Security/common) | D-ING-07, 08, 09; EXT-03, 04, 05 | | | |
| Omayma (Tenants/memberships) | D-ING-07, 08, 10 (tenant FK), 15; EXT-01, 02, 03 | | | |
| Abdo (Ingestion) | D-ING-01..18 (proposer) | | | |
| Team / lead | D-ING-10, 11, 12, 14, 15, 18; EXT-05, 06 | | | |

---

## 5. Phase 1 / Phase 2 hand-off (after sign-off)

- **Phase 1 (PDF p.23):** Khalil + Omayma lead auth/tenant/membership; Abdo keeps the module skeleton building (`./mvnw test` green) and prepares test scaffolding/openapi annotations for the 9 endpoints (no business logic merged before contracts are signed).
- **Phase 2 (PDF p.23):** implement issues in order from `05-github-issues.md`:
  `#3 MinIO storage adapter` → `#1 DataSource CRUD` → `#2 CSV upload and validation` → `#4 detected columns/sample preview` → `#5 column mapping` → `#6 row validation/quarantine` → `#7 IngestionJob counters/status` → `#8 call Adam import interface`.
- **Phase 3 (PDF p.23):** complete file validation (`XLSX`) and hardening; **Phase 5:** cross-tenant/role/duplicate/failure tests, CI, docs.
- Git rules (PDF p.21): short-lived feature branches from `develop` (main stable), one PR per issue with at least one peer review, module-prefixed Flyway versions from the shared register, OpenAPI + module README updated when contracts change, no secrets in Git, no duplicate entities/enums/shared DTOs.
