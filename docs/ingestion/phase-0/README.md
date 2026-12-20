# Phase 0 Pack — Ingestion & Canonical Review Contract v1

**Owner:** Abdo — Data Sources, Ingestion & File Upload (`ingestion/`)
**Status:** DRAFT — PROPOSED for team sign-off (Phase 0: contracts/design only, no production code)
**Source of truth:** `ReviewSense_Spring_Boot_Team_Plan (1).pdf` — Section 4 (pp. 7–8), Sections 10–14 (pp. 19–23)

---

## Why this pack exists

Phase 0 exit condition (PDF p. 23):

> **Phase 0 — Contract/design:** *All six: finalize UML, enums, canonical review schema, tenant model, payment provider decision, API conventions, migration numbering and package structure.*
> **Exit condition:** *Signed-off contracts and buildable repository skeleton.*

PDF p. 19: *"Agree a versioned schema before Abdo, Hiba and Adam implement integrations."*
PDF p. 22: *"Dependencies: list the interface/contract needed from another module; agree it before implementation."*

This pack contains Abdo's Phase 0 proposals. Every proposal has a **proposed default** and a named **approver**, so the team can sign off quickly (or amend one line) instead of starting from a blank page.

---

## Contents

| File | What it is | Needs sign-off from |
|---|---|---|
| [`01-canonical-review-contract.md`](01-canonical-review-contract.md) | Canonical review record v1: fields, nullability, limits, JSON example, proposed `CanonicalReviewDto`, dedup/identity rules, versioning | Adam, Hiba, Abdo |
| [`02-ingestion-data-model.md`](02-ingestion-data-model.md) | 5 ingestion entities/tables, constraints, indexes, `IngestionStatus` state machine, reason codes, idempotence rules, UML update proposal | Omayma, Adam, team |
| [`03-ingestion-api-contract.md`](03-ingestion-api-contract.md) | 9 REST endpoints (PDF p. 7): requests, responses, status codes, error envelope, limits, roles, idempotence | Khalil, Omayma, team |
| [`04-decisions-and-signoff.md`](04-decisions-and-signoff.md) | Decision register D-ING-01..18 (proposed default, approver, impact) + sign-off log | All approvers |
| [`05-github-issues.md`](05-github-issues.md) | Parent issue + 8 `[ING]` deliverable issues using the PDF p. 22 template, with acceptance criteria | Abdo |
| [`draft_ingestion_schema.sql`](draft_ingestion_schema.sql) | DRAFT PostgreSQL DDL for the 5 ingestion tables — **do not move to `src/main/resources/db/migration` until D-ING-10 is signed** | Team (Flyway + version register) |

---

## Verified current state (at time of writing)

- `ingestion/` contains only: 5 empty entity classes (`DataSource`, `UploadedFile`, `ColumnMapping`, `IngestionJob`, `RejectedRow`), 2 enums (`SourceType`, `IngestionStatus`), and empty folders with `.gitkeep` (`controller`, `service`, `repository`, `dto/request`, `dto/response`, `mapper`, `storage/minio`, `parser/csv`, `parser/xlsx`, `validation`, `event`).
- 0 ingestion tables in PostgreSQL, 0 endpoints, 0 lines of business code.
- Hand-off contract already implemented by Adam: `ReviewImportService.importReviews(UUID tenantId, UUID sourceId, List<CanonicalReviewDto> reviews)` → `ImportResult`; `CanonicalReviewDto` currently has `(reviewText, rating, reviewDate, externalId, language)` — missing `eventId`, `ingestedAt`, `schemaVersion` and uses `externalId` instead of `externalReviewId`.
- Missing shared foundations (not Abdo-owned): real `Tenant` entity/table and `Membership(tenant_id, role)` (Omayma), active-tenant resolver + global error format (Khalil), Flyway (team), MinIO in `pom.xml`/compose (team/infra).
- Backend `pom.xml` has no Flyway, no MinIO client, no multipart tuning. `src/main/resources/db/migration/` has only `V3__reviews_processing.sql`.

See `04-decisions-and-signoff.md` for the full dependency/blocker list.

---

## Phase 0 exit criteria for Abdo's part

- [ ] D-ING-01..06 + D-ING-18 (canonical schema, dedup, status transitions) signed by Adam, Hiba, Abdo.
- [ ] D-ING-07..09 (tenant context, role matrix, error format/pagination) answered by Khalil + Omayma.
- [ ] D-ING-10 (Flyway + migration number range) allocated by the team.
- [ ] D-ING-11 (storage: MinIO timing, port/adapter) and D-ING-12..13 (upload limits, duplicate upload policy) signed.
- [ ] D-ING-14..17 (job idempotence, retention, source naming, `EXTERNAL` ownership) signed or explicitly deferred with owner + date.
- [ ] UML ingestion section update proposed (in `02-ingestion-data-model.md`) and PR opened in `ReviewSense-infrastructure`.
- [ ] 8 `[ING]` issues created in GitHub from `05-github-issues.md`.
- [ ] Backend still builds (`./mvnw test` green) — this pack adds docs only.

---

## Suggested 30-minute review agenda

1. **Adam + Hiba (10 min):** `01-canonical-review-contract.md` — naming (`externalReviewId`), new fields (`eventId`, `ingestedAt`, `schemaVersion`), who generates `eventId`, limits, the content-hash uniqueness edge in `ReviewService`.
2. **Khalil + Omayma (10 min):** active tenant context contract, role matrix for ingestion, error envelope + pagination, `tenants`/`memberships` availability.
3. **Team (10 min):** Flyway adoption + migration number range, MinIO timing (PostgreSQL first / MinIO next), retention policy, `SourceType.EXTERNAL` ownership, GitHub issues created.

Record outcomes in the sign-off log at the end of `04-decisions-and-signoff.md`.

---

## Hard rules respected by this pack (PDF pp. 19–22)

- No module trusts a client-supplied `tenantId`; tenant scope is enforced server-side from verified active tenant context.
- Ingestion hands accepted records to Adam only through `ReviewImportService` (or a versioned canonical review event); never writes to Adam's repositories.
- `IngestionJob` ≠ `ProcessingJob`; no reuse of `ProcessingStatus`.
- API enum values are uppercase strings (`CSV`, `PARTIALLY_COMPLETED`, ...).
- One issue per deliverable; PR + peer review; module-prefixed Flyway versions from a shared register; no secrets in Git (only `.env.example` placeholders).
- Uploaded content is untrusted; exported spreadsheet content is sanitized against formula injection.

---

## Phase 2 implementation status (branch `feat/ingestion-phase-2`, started before Phase 0 sign-off)

The five ingestion entities, repositories, CSV parser, row validator, `FileStoragePort` + local filesystem adapter,
the four ingestion services, the nine REST endpoints in `03-ingestion-api-contract.md`, and unit/API tests are implemented
in `ReviewSense-backend/src/main/java/.../ingestion/`. Ingestion hands rows to Adam only through
`ReviewImportService.importReviews(...)`.

**Deviations / temporary bridges until the open decisions are signed (all tracked as TODOs in code):**

| Topic | Current Phase 2 state | Pending owner / decision |
|---|---|---|
| Active tenant + role | `TenantContextResolver` temporarily uses the placeholder tenant `00000000-0000-0000-0000-000000000000` (same as existing `ReviewController`), the authenticated user id, and role `OWNER`. No `tenants`/`memberships` rows exist yet, so the 403 read-only role path cannot be exercised end-to-end. | D-ING-07, D-ING-08, EXT-02, EXT-03 (Khalil, Omayma) |
| Storage | `LocalFileStorageAdapter` (`reviewsense.storage.type=local`) only. No MinIO dependency/service/compose yet; `minio` adapter is deferred. Prod `ddl-auto=validate` + local default are not production-ready. | D-ING-11 (team/infra) |
| Flyway | Not added to `pom.xml`; dev schema is created by `spring.jpa.hibernate.ddl-auto=update`. `draft_ingestion_schema.sql` stays a draft (now includes `uploaded_file.data_row_count`). | D-ING-10 (team) |
| Confirm processing | Synchronous within the request (contract permits it); returns `202` for created/retried jobs and `200` for an existing non-`FAILED` job. A background worker can replace it later without changing the API. | D-ING-14 (team) |
| Error envelope | `GlobalExceptionHandler` emits `ApiErrorResponse` (`timestamp,status,errorCode,message,path,fieldErrors`) for ingestion/API exceptions. 401/403 raised by Spring Security filters still use Khalil's existing `CustomAuthenticationEntryPoint` / `CustomAccessDeniedHandler` body. | D-ING-09 (Khalil, team) |
| Canonical DTO | `RowValidator` builds the current 5-field `CanonicalReviewDto(reviewText, rating, reviewDate, externalId, language)`; `eventId`, `ingestedAt`, `schemaVersion` and the `externalReviewId` rename are not applied. | D-ING-01..06 (Adam, Hiba, Abdo) |
| `raw_row` retention | Stored, joined with `|`, truncated to 500 chars on every validation/import rejection. | D-ING-15 (team, Omayma) |
