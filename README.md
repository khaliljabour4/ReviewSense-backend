# ReviewSense Backend MVP

Spring Boot REST API for authenticated workspace management, CSV review ingestion, sentiment processing, and dashboard summaries.

## Requirements and run

- Java 17+
- Maven Wrapper included

The default `dev` profile uses an in-memory H2 database:

```bash
./mvnw spring-boot:run
```

To keep local settings between runs, copy `.env.example` to `.env` in this
directory and fill in your database and MinIO values. Spring Boot loads this
file automatically, and Git ignores it. Do not commit `.env`.

Run checks/package:

```bash
./mvnw test
./mvnw package
```

To use the local PostgreSQL service, configure its connection and a private JWT key:

```bash
SPRING_PROFILES_ACTIVE=prod \
DATABASE_URL=jdbc:postgresql://localhost:5432/reviewsense \
DATABASE_USERNAME=reviewsense_user \
DATABASE_PASSWORD=reviewsense \
JWT_SECRET='replace-with-a-private-secret-at-least-32-characters' \
AI_SERVICE_URL=http://localhost:8000 \
./mvnw spring-boot:run
```

Hibernate uses `ddl-auto=update`; use a managed migration process before production deployment. CSV bytes are stored in object storage, never in the datasets database row. The database stores only the object key and CSV metadata.

### CSV object storage

Storage settings can be provided as Spring properties or environment variables:

| Property | Environment variable | Default |
|---|---|---|
| `app.storage.provider` | `STORAGE_PROVIDER` | `local` |
| `app.storage.minio.endpoint` | `MINIO_ENDPOINT` | `http://localhost:9000` |
| `app.storage.minio.access-key` | `MINIO_ACCESS_KEY` | `minioadmin` |
| `app.storage.minio.secret-key` | `MINIO_SECRET_KEY` | `minioadmin` |
| `app.storage.minio.bucket` | `MINIO_BUCKET` | `reviewsense-uploads` |
| `app.storage.minio.region` | `MINIO_REGION` | `us-east-1` |
| `app.storage.local.directory` | `LOCAL_STORAGE_DIRECTORY` | `./data/uploads` |

The default `local` provider streams files to the configured local directory and is suitable for development/tests. Set `STORAGE_PROVIDER=minio` to select MinIO; MinIO credentials are not required for local mode. MinIO buckets are checked and created on first upload. For example, start a local MinIO server with persistent data:

```bash
docker run -d --name reviewsense-minio \
  -p 9000:9000 -p 9001:9001 \
  -e MINIO_ROOT_USER=minioadmin \
  -e MINIO_ROOT_PASSWORD=replace-with-a-private-password \
  -v reviewsense_minio_data:/data \
  quay.io/minio/minio server /data --console-address ":9001"
```

Port **9000** is the S3 API endpoint used by the backend; port **9001** is the web console and must not be configured as `MINIO_ENDPOINT`. Configure and run the backend against MinIO with:

```bash
STORAGE_PROVIDER=minio \
MINIO_ENDPOINT=http://localhost:9000 \
MINIO_ACCESS_KEY=minioadmin \
MINIO_SECRET_KEY=replace-with-a-private-password \
MINIO_BUCKET=reviewsense-uploads \
MINIO_REGION=us-east-1 \
./mvnw spring-boot:run
```

Each object key is `<workspaceId>/<datasetId>.csv`; dataset rows retain that key and never retain CSV content. Existing installations that have a non-null `raw_csv` column should apply `src/main/resources/db/migration/V4__dataset_object_storage.sql` before accepting new uploads. Existing rows with legacy CSV text continue to be processable; newly uploaded CSV files use object storage only.

The configured upload cap is **20 MiB per file** (21 MiB multipart request cap). Uploads and CSV reads use streams, and processing parses one CSV row at a time with batches of 50 reviews, but processing still runs in a database transaction and relies on the current JPA persistence context. It has not been load-tested or optimized for very large files; do not raise the cap based on streaming I/O alone. Reverse proxies and MinIO should enforce compatible limits.

## API

All routes are prefixed with `/api/v1`. Except registration/login, requests require `Authorization: Bearer <token>`. Access tokens are stateless and expire after 15 minutes. There are no refresh-token endpoints.

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/auth/register` | Register with company name, name, email and password; return an access token |
| `POST` | `/auth/login` | Authenticate and return an access token |
| `GET` | `/users/me` | Current user |
| `GET` | `/users/me/summary` | Current-user profile and owned workspace/dataset/review/analysis counts |
| `PUT` | `/users/me` | Update first name, last name and company name |
| `PUT` | `/users/me/password` | Change password after verifying the current password |
| `GET`, `POST` | `/workspaces` | List or create the caller's workspaces |
| `GET`, `PUT`, `DELETE` | `/workspaces/{workspaceId}` | Read, update, or delete an owned workspace |
| `POST` | `/workspaces/{workspaceId}/datasets` | Upload a CSV (`multipart/form-data`, field `file`) |
| `GET` | `/workspaces/{workspaceId}/datasets` | List workspace datasets |
| `GET` | `/datasets/{datasetId}` | Dataset metadata and processing status |
| `PUT` | `/datasets/{datasetId}/mapping` | Set CSV column mappings |
| `POST` | `/datasets/{datasetId}/process` | Queue asynchronous processing; returns `202` |
| `GET` | `/reviews?workspaceId=...` | Page reviews; optional `sourceId`, `language`, `minRating`, `maxRating` |
| `GET` | `/reviews/{reviewId}?workspaceId=...` | Read a review and its analysis |
| `GET`, `POST` | `/workspaces/{workspaceId}/products` | List or create workspace products |
| `GET` | `/workspaces/{workspaceId}/products/{productId}` | Read a product |
| `GET` | `/dashboard/overview?workspace=...` | Workspace dashboard overview |
| `GET` | `/workspaces/{workspaceId}/dashboard/overview` | Same dashboard route, nested under a workspace |

Register with:

```json
{
  "email": "you@example.com",
  "password": "at least 12 characters",
  "companyName": "Example Company",
  "firstName": "Ari",
  "lastName": "Example"
}
```

Register and login return the same shape:

```json
{
  "token": "<access-token>",
  "user": {
    "id": "<uuid>",
    "firstName": "Ari",
    "lastName": "Example",
    "companyName": "Example Company",
    "email": "you@example.com"
  }
}
```

The summary endpoint returns only this profile/count DTO (with counts scoped to the user's owned workspaces):

```json
{
  "id": "<uuid>",
  "firstName": "Ari",
  "lastName": "Example",
  "companyName": "Example Company",
  "email": "you@example.com",
  "workspaceCount": 1,
  "datasetCount": 2,
  "reviewCount": 80,
  "analysisCount": 80,
  "storageProvider": "local"
}
```

Registration requires a company name. The legacy `fullName` property is also accepted and split into first/last names. Duplicate email addresses return `409`. Passwords are BCrypt-hashed, and account password changes require the current password.

### CSV mapping and processing

CSV uploads accept comma, semicolon, tab, and pipe delimiters, quoted fields, and a UTF-8 BOM. Column matching is case-insensitive and ignores punctuation. Automatic mappings include:

| CSV header examples | Review field |
|---|---|
| `Title`, `Review`, `ReviewText`, `Text`, `Content`, `Body` | `reviewText` |
| `Repository_name`, `Product`, `ProductName` | `productName` |
| `Rating`, `Stars` | `rating` |
| `Date`, `ReviewDate`, `Timestamp` | `reviewDate` |
| `Id`, `ExternalId` | `externalId` |
| `Language`, `Lang` | `language` |

For the demo CSV (`Title,Priority,Repository_name,Responsable`), `Title` and `Repository_name` are mapped automatically; the other columns are ignored. If no review text column is detected, set one before processing. Mapping keys are source headers and values are target fields:

```json
{
  "mapping": {
    "Title": "reviewText",
    "Repository_name": "productName"
  }
}
```

Dataset states are `NEEDS_MAPPING`, `READY`, `QUEUED`, `PROCESSING`, `COMPLETED`, and `FAILED`. A completed dataset cannot be processed again (`409`). Processing deduplicates per dataset by external ID, or by normalized text/date when no external ID exists. Dataset status includes row counts, accepted/rejected counts, and any processing error.

## AI integration

Set `AI_SERVICE_URL` (default `http://localhost:8000`). `HttpAiClient` sends one request per review to `POST /predict` with `{"text":"..."}`. If `/predict` returns `404`, it retries once at `POST /analyze`. It accepts common result properties (`sentiment`, `label`, `confidence`, `score`, and score maps under `scores`) and stores a normalized `POSITIVE`, `NEGATIVE`, `NEUTRAL`, or `MIXED` label. The MVP does not assume an AI batch protocol.

For local/integration tests, set `AI_MOCK=true` to activate the deterministic mock client. Otherwise the HTTP client is enabled (`AI_MOCK=false` by default).

## Data and access boundaries

The MVP tables are `users`, `workspaces`, `datasets`, `reviews`, and `analysis_results`; products and aspect results are supporting tables. Existing UML scaffold entities remain in the project and may create additional tables. Every workspace-scoped controller verifies that the authenticated user owns the requested workspace; resources belonging to another user are reported as not found.

CORS allows `http://localhost:4200` by default. Override with `APP_CORS_ALLOWED_ORIGIN` (Spring relaxed binding for `app.cors.allowed-origin`) when serving the frontend elsewhere.
