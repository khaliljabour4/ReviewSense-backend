# 01 — Canonical Review Contract v1 (Proposal)

**Status:** PROPOSED — requires sign-off from **Adam** (Reviews/processing), **Hiba** (Integrations), **Abdo** (Ingestion)
**Related decisions:** D-ING-01, D-ING-02, D-ING-03, D-ING-04, D-ING-05, D-ING-06
**References:** PDF p. 19 (canonical review contract, contract table), p. 21 (contract tests), p. 22 (issue template), p. 23 (sign-off)

---

## 1. Purpose

One canonical review record must be produced by **three** sources and consumed by **one** owner:

- **Abdo** — file ingestion (CSV first, then XLSX)
- **Hiba** — external integrations / webhooks
- **Adam** — review persistence and processing

PDF p. 19 requires an agreed versioned schema **before** Abdo, Hiba and Adam implement integrations, with minimum fields:

> `eventId, tenantId, sourceId, externalReviewId (nullable), reviewText, rating (nullable), language (nullable), reviewDate (nullable), ingestedAt, schemaVersion`. Validate tenant/source ownership on receipt.

PDF p. 19 also requires: *"Call agreed ReviewImportService or publish versioned canonical review event; do not access Adam's repository."*

---

## 2. Current implementation (verified in repo)

```java
// reviews/dto/CanonicalReviewDto.java
public record CanonicalReviewDto(
        String reviewText,
        Integer rating,
        OffsetDateTime reviewDate,
        String externalId,
        String language
) {}
```

```java
// reviews/service/ReviewImportService.java
public interface ReviewImportService {
    ImportResult importReviews(UUID tenantId, UUID sourceId, List<CanonicalReviewDto> reviews);
}
```

```java
// reviews/dto/ImportResult.java
public record ImportResult(
        int acceptedCount,
        int duplicateCount,
        int rejectedCount,
        List<RejectedItem> rejectedItems
) {
    public record RejectedItem(int inputIndex, String reasonCode, String message) {}
}
```

`ReviewService.importReviews(...)` is already implemented (`@Transactional`):
- blank `reviewText` → rejected item with `reasonCode = "EMPTY_TEXT"`;
- duplicate detection: if `externalId` is non-blank → exists by `(tenantId, sourceId, externalId)`, else exists by `(tenantId, sourceId, contentHash)`;
- stores `Review(tenantId, sourceId, externalId, contentHash, reviewText, rating, reviewDate, language)`.

### Gap analysis vs PDF p. 19

| PDF minimum field | Current `CanonicalReviewDto` | Current DB `review` (V3) | Gap |
|---|---|---|---|
| `eventId` | — | — | **missing** (D-ING-02) |
| `tenantId` | method parameter | `tenant_id UUID NOT NULL` | kept as method parameter in Java; envelope field in JSON event (D-ING-03) |
| `sourceId` | method parameter | `source_id UUID NOT NULL` | same (D-ING-03) |
| `externalReviewId` (nullable) | `externalId` | `external_id VARCHAR(255)` | **naming mismatch** (D-ING-01) |
| `reviewText` | `reviewText` | `review_text TEXT NOT NULL` | present; max length undefined (D-ING-04) |
| `rating` (nullable) | `rating` | `rating INTEGER` | present; range undefined (D-ING-04) |
| `language` (nullable) | `language` | `language VARCHAR(16)` | present; format undefined (D-ING-04) |
| `reviewDate` (nullable) | `reviewDate` | `review_date TIMESTAMPTZ` | present; UTC canonicalization undefined (D-ING-04) |
| `ingestedAt` | — | — | **missing** (D-ING-02) |
| `schemaVersion` | — | — | **missing** (D-ING-02) |

Naming is inconsistent in existing artifacts: UML class diagram `Review` says `externalReviewId`, JPA `Review.java` says `externalId` mapped to column `external_id`, and `CanonicalReviewDto` says `externalId`. Proposal: **canonical name everywhere is `externalReviewId`**; DB column remains `external_id` (owned by Adam).

---

## 3. Canonical Review Record v1 — wire/event schema (JSON)

| Field | JSON type | Java type | Null? | Constraints / rules (proposed defaults) | Produced by |
|---|---|---|---|---|---|
| `eventId` | string (UUID) | `UUID` | no | UUID v4, one per emitted canonical record; replaying the same emission reuses the same value | Producer (Abdo / Hiba) |
| `tenantId` | string (UUID) | `UUID` | no | Verified active tenant (server-side); **never trusted from client payload**; must match `sourceId` ownership | Server auth context (envelope) / method arg |
| `sourceId` | string (UUID) | `UUID` | no | Must reference a `DataSource` owned by `tenantId` (validated on receipt) | Producer (Abdo: `DataSource.id`; Hiba: its source reference) |
| `externalReviewId` | string | `String` | yes | Trim; blank → `null`; max 255 chars; when non-null unique within `(tenantId, sourceId)` | Producer |
| `reviewText` | string | `String` | no | Non-blank after trim; max 10,000 chars | Producer |
| `rating` | integer | `Integer` | yes | Integer 1..5 inclusive | Producer |
| `language` | string | `String` | yes | Lowercase ISO 639-1 (`en`, `fr`, `ar`, ...); blank → `null`; max 16 chars | Producer |
| `reviewDate` | string (ISO-8601 with offset) | `OffsetDateTime` | yes | Parseable ISO-8601; canonicalized to UTC, truncated to seconds: `withOffsetSameInstant(UTC).truncatedTo(SECONDS)` | Producer |
| `ingestedAt` | string (ISO-8601 instant) | `Instant` | no | Producer server time (UTC) when the record was ingested/canonicalized | Producer (clock) |
| `schemaVersion` | string | `String` | no | `"1"` for this version | Producer (constant) |

**Enum/string convention:** API values are uppercase strings (PDF p.19); field values like `language` follow their own standard (lowercase ISO codes).

### Example (`schemaVersion = "1"`)

```json
{
  "eventId": "3f0c9d1e-6a8b-4c62-9f0e-2d1b7a5c4e11",
  "tenantId": "0f8fad5b-d9cb-469f-a165-70867728950e",
  "sourceId": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
  "externalReviewId": "rev-1001",
  "reviewText": "Great product, fast shipping.",
  "rating": 5,
  "language": "en",
  "reviewDate": "2026-11-30T18:22:00Z",
  "ingestedAt": "2026-12-20T14:05:11Z",
  "schemaVersion": "1"
}
```

---

## 4. Proposed Java contract (needs Adam's approval)

### Option A — RECOMMENDED: `tenantId`/`sourceId` stay explicit method parameters

```java
// reviews/dto/CanonicalReviewDto.java (proposed v1)
public record CanonicalReviewDto(
        UUID eventId,
        String externalReviewId,
        String reviewText,
        Integer rating,
        OffsetDateTime reviewDate,
        String language,
        Instant ingestedAt,
        String schemaVersion
) {}
```

```java
// reviews/service/ReviewImportService.java (unchanged signature)
ImportResult importReviews(UUID tenantId, UUID sourceId, List<CanonicalReviewDto> reviews);
```

Why A: no duplication of `tenantId`/`sourceId` (already parameters), smaller diff in Adam's `ReviewService` (rename `dto.externalId()` → `dto.externalReviewId()`; other new fields are carried but ignored unless Adam chooses to persist them). The JSON event still contains `tenantId` and `sourceId` as envelope fields, and the ingestion service must validate source ownership before calling.

### Option B — include `tenantId`/`sourceId` inside the DTO

Only if Adam/Hiba prefer a single self-contained record (e.g. for publishing/consuming versioned events). Impact: duplicate parameters in `importReviews(...)` or a signature change, plus every future caller passes both. Not recommended for the Java interface; acceptable for the JSON event envelope.

### Field-by-field impact on existing `ReviewService.importReviews`

| New field | Impact on existing code |
|---|---|
| `eventId` | None unless Adam chooses to persist it (optional, not needed for v1 dedup). |
| `ingestedAt` | None unless Adam persists it (optional). |
| `schemaVersion` | None if checked by caller/producer; Adam may defensively reject values other than `"1"` (proposed reason `UNSUPPORTED_SCHEMA_VERSION`). |
| `externalId` → `externalReviewId` | Rename in DTO accessor (`dto.externalReviewId()`); DB column `external_id` unchanged. |

DB column mapping (`review` table, Adam-owned): `external_id` ← `externalReviewId`; `review_text` ← `reviewText`; `rating` ← `rating`; `review_date` ← `reviewDate`; `language` ← `language`; `tenant_id`/`source_id` ← method args. `event_id`/`ingested_at`/`schema_version` are **not** stored in `review` by v1 proposal (ask Adam if he wants an `event_id UUID` column with unique constraint for replay protection — separate decision).

---

## 5. Producer rules (Abdo file ingestion and Hiba webhooks)

1. **Tenant/source ownership:** resolve `tenantId` from the verified active tenant context; verify `sourceId` belongs to that tenant before emitting/importing (PDF p.19 *"Validate tenant/source ownership on receipt"*).
2. **Canonicalization before batching:**
   - `reviewDate` → UTC, truncated to seconds (`OffsetDateTime` ISO-8601 with `Z`).
   - `externalReviewId` → trim; blank → `null`.
   - `language` → trim + lowercase; blank → `null`.
   - `rating`: integer only (CSV/XLSX cells like `"5.0"` or `"five"` are rejected by row validation, not coerced silently — see `02-ingestion-data-model.md` reason codes).
   - `reviewText`: keep original text (do not alter content); only validate non-blank + max length.
3. **Event metadata:** `eventId = UUID.randomUUID()` per record; `ingestedAt = Instant.now()` at canonicalization; `schemaVersion = "1"`.
4. **Batch size:** at most **500** records per `importReviews` call (D-ING-05); larger files are chunked by Abdo, preserving original row index mapping.
5. **Partial failures:** map `ImportResult.RejectedItem.inputIndex` (0-based index inside the submitted batch) back to the source file row number; persist as `rejected_row` (see `02-ingestion-data-model.md`).
6. **No repository access:** callers never touch `ReviewRepository`, `ReviewAnalysisRepository` or `review` tables directly.

---

## 6. Deduplication and identity rules (v1 — freezes current `ReviewService` behaviour)

Algorithm (as currently implemented in `ReviewService.importReviews`, lines 31–65):

1. If `reviewText == null || reviewText.isBlank()` → rejected: `RejectedItem(inputIndex, "EMPTY_TEXT", "reviewText is required")`; nothing stored.
2. Compute `contentHash`:
   ```
   normalized = reviewText.trim().toLowerCase() + "|" + (reviewDate != null ? reviewDate.toString() : "null") + "|" + sourceId
   contentHash = lowercaseHex( SHA-256( UTF-8( normalized ) ) )   // 64 hex chars
   ```
3. If `externalReviewId` is non-blank: duplicate iff a review exists with `(tenantId, sourceId, externalId)`.
   Else: duplicate iff a review exists with `(tenantId, sourceId, contentHash)`.
4. Duplicate → `duplicateCount++`; nothing stored; not an error (no rejected row).
5. Otherwise insert review (`tenantId, sourceId, externalId, contentHash, reviewText, rating, reviewDate, language`); `acceptedCount++`.

DB constraints backing this (existing `V3__reviews_processing.sql`):
- `uk_review_tenant_source_external UNIQUE (tenant_id, source_id, external_id)`
- `uk_review_tenant_source_contenthash UNIQUE (tenant_id, source_id, content_hash)`

Consequences/requirements:
- Same review text from two different sources is **not** a duplicate (hash includes `sourceId`).
- Same `externalReviewId` with edited text is a duplicate (identity is the external id).
- Because `reviewDate.toString()` feeds the hash, producers **must** canonicalize `reviewDate` to UTC-truncated-to-seconds; otherwise the same instant with different offsets produces different hashes. Recommend Adam also normalize inside `ReviewService` for defense in depth.

### Known edge to resolve with Adam (blocking bulk imports)

`uk_review_tenant_source_contenthash` is unconditional in `Review.java` / V3. If two records share the same text/date/source but have **different** non-null `externalReviewId` values, the service's external-id check says "not duplicate", then the second insert fails with a DB unique-constraint violation (5xx / failed batch).

Proposed fix (Adam's call, needs a small migration from Adam):
- make content-hash uniqueness apply only when `external_id IS NULL`:
  `CREATE UNIQUE INDEX uk_review_tenant_source_contenthash_null_ext ON review (tenant_id, source_id, content_hash) WHERE external_id IS NULL;`
- and rely on `uk_review_tenant_source_external` when `external_id IS NOT NULL`.

Also recommended (tiny, non-breaking): use `toLowerCase(Locale.ROOT)` in `calculateHash` to avoid locale-dependent hashes (e.g. Turkish locale).

### Mapping to `IngestionJob` counters

| Counter | Meaning |
|---|---|
| `receivedCount` | Total data rows read from the file (excluding header) |
| `acceptedCount` | Rows accepted and persisted by Adam (`ImportResult.acceptedCount`) |
| `duplicateCount` | Rows classified duplicate by Adam (`ImportResult.duplicateCount`) |
| `rejectedCount` | Rows rejected by Abdo validation **plus** `ImportResult.rejectedCount` |
| invariant | `receivedCount = acceptedCount + rejectedCount + duplicateCount` (at job completion) |

---

## 7. Versioning rules

- Current version: **`schemaVersion = "1"`** (string).
- Backwards-compatible additions (new optional fields ignored by consumers) may stay in `"1"` only with Adam + Hiba + Abdo agreement; any breaking change → `"2"` and a new section in this document.
- For the in-process Java interface, a breaking change means a coordinated change to `CanonicalReviewDto` + `ReviewImportService` in the same PR with all callers updated.
- Consumers should reject unknown schema versions explicitly (proposed reason code `UNSUPPORTED_SCHEMA_VERSION`).
- Contract tests (PDF p.21) must assert the field names/nullability above for every producer.

---

## 8. Open points for sign-off

| ID | Question | Proposed default | Approver |
|---|---|---|---|
| D-ING-01 | Canonical field name: `externalId` vs `externalReviewId`? | Rename DTO/JSON field to `externalReviewId`; DB column `external_id` unchanged | Adam, Hiba, Abdo |
| D-ING-02 | Add `eventId`, `ingestedAt`, `schemaVersion` to `CanonicalReviewDto`? Who generates them? | Yes; producer generates `eventId` (UUID v4) and `ingestedAt` (UTC clock); `schemaVersion = "1"` | Adam, Hiba, Abdo |
| D-ING-03 | Is `tenantId`/`sourceId` inside the DTO or method args? | Method args in Java (Option A); envelope fields in JSON event | Adam, Hiba, Abdo |
| D-ING-04 | Field limits and formats | `reviewText` non-blank ≤ 10,000 chars; `rating` 1..5 integer; `language` ISO 639-1 lowercase; `reviewDate` UTC truncated to seconds; `externalReviewId` ≤ 255; max lengths as in table | Adam, Hiba, Abdo |
| D-ING-05 | Max batch size per `importReviews` call | 500 records; Abdo chunks larger files | Adam, Abdo |
| D-ING-06 | Are dedup rules and the content-hash formula frozen as v1? Include the edge fix? | Yes, freeze v1; adopt partial unique index for content hash when `external_id IS NULL`; `Locale.ROOT` | Adam, Hiba, Abdo |

### Sign-off

| Approver | Role | Decision (APPROVED / CHANGES REQUESTED) | Date |
|---|---|---|---|
| Adam | Reviews & processing owner | | |
| Hiba | Integrations owner | | |
| Abdo | Ingestion owner | | |
