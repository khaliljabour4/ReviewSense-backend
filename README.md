# ReviewSense Backend

ReviewSense is a Spring Boot backend for collecting, ingesting, processing, and analyzing customer reviews. The target architecture is a modular monolith: business areas own their controllers, services, repositories, DTOs, entities, events, and providers while sharing one Spring application and PostgreSQL database.

This repository is currently an **architecture scaffold**, not a feature-complete backend. The module and class skeletons follow the supplied UML; most classes intentionally have no fields or behavior yet so the team can implement them.

## Technology Stack

- Java 17
- Spring Boot 4.2.0
- Spring Web MVC
- Spring Security
- Spring Data JPA
- Bean Validation
- PostgreSQL
- Lombok
- Maven Wrapper
- Spring Boot Actuator

## Architecture Overview

```mermaid
flowchart LR
    Client[Web or API client] --> API[REST API / Spring MVC]
    API --> Security[Security, JWT, and tenant authorization]
    Security --> Controllers[Feature controllers]
    Controllers --> Services[Application services]
    Services --> Repositories[Spring Data repositories]
    Repositories --> PostgreSQL[(PostgreSQL)]

    Ingestion[Ingestion] --> Jobs[Processing jobs]
    Jobs --> AI[FastAPI AI inference service]
    AI --> ReviewAnalysis[Review analysis]
    ReviewAnalysis --> Analytics[Analytics]
    ReviewAnalysis --> Notifications[Notifications]

    Services --> Audit[Audit events]
    Billing[Billing providers/webhooks] --> Services
    Integrations[External integrations/webhooks] --> Services
    Ingestion --> MinIO[(MinIO object storage)]
    Services -. optional async transport .-> Kafka[(Kafka)]
```

The backend follows a layered architecture inside each domain module:

1. **HTTP/API layer** — REST controllers receive requests and expose application operations.
2. **Application/service layer** — services coordinate business rules and use-case workflows.
3. **Domain/entity layer** — JPA entities represent persisted business data.
4. **Persistence layer** — Spring Data repositories persist entities in PostgreSQL.
5. **Provider/adapter layer** — infrastructure adapters isolate external systems such as the FastAPI inference service, MinIO object storage, Redis, Trino, payment providers, and review integrations.
6. **Cross-cutting concerns** — authentication, authorization, auditing, usage tracking, validation, and tenant isolation are shared across modules.

FastAPI and MinIO are external service boundaries in the UML, not dependencies implemented in this repository. Kafka is optional for the MVP; the initial implementation can use in-process application events or another simple background-job mechanism.

### Multi-Tenancy

The project is designed around tenants and memberships:

- **Tenant** represents a customer organization or workspace.
- **User** represents a global account.
- **Membership** links a user to a tenant and defines a tenant role.
- **TenantRole** controls permissions inside a tenant.
- **Invitation** represents a pending membership invitation.
- **BusinessProfile** stores business-specific configuration for the tenant.

Tenant identity and authorization helpers are expected to live under `common/tenant` and `memberships/authorization`. Request handlers should resolve the active tenant, verify membership, and prevent access to resources owned by another tenant.

### Security

The `security` package implements a stateless Spring Security filter chain:

- `JwtAuthenticationFilter` validates bearer JWTs and reloads the enabled user and role from the database.
- `JwtService` issues short-lived HS256 access tokens and validates token type, signature, and expiry.
- `JwtProperties` binds the signing secret and token lifetimes from configuration.
- Authentication and authorization handlers return JSON `401` and `403` responses.
- Passwords are hashed with BCrypt. Refresh tokens are random, rotated on use, revocable on logout, and stored only as SHA-256 hashes.

Email-verification and password-reset token entities are present, but their delivery/workflows await an email provider.

## Main Business Domains

| Module | Responsibility |
|---|---|
| `auth` | Authentication, refresh tokens, email verification, and password changes |
| `users` | Global user accounts, profile data, roles, and DTO mapping |
| `tenants` | Tenant/workspace lifecycle and tenant status |
| `memberships` | Tenant membership, invitations, roles, and authorization |
| `businesses` | Business profile and tenant-specific business configuration |
| `ingestion` | Uploads, data sources, CSV/XLSX parsing, validation, and ingestion jobs |
| `processing` | Asynchronous review processing and processing-job lifecycle |
| `reviews` | Review records, sentiment results, aspect results, and review analysis |
| `analytics` | Aggregations and analytics through Redis, Trino, or mock providers |
| `integrations` | External review platforms, credentials, synchronization, and webhooks |
| `billing` | Plans, subscriptions, invoices, payment events, and payment-provider adapters |
| `usage` | Usage metrics and account usage records |
| `notifications` | Notification rules, notification records, events, and delivery |
| `audit` | Immutable audit events for significant system actions |
| `common` | Shared configuration, exceptions, responses, tenancy, validation, and events |

## Ingestion and Processing Pipeline

The intended review data flow is:

```mermaid
flowchart TD
    A[Upload file or external integration] --> B[Create data source]
    B --> C[Create ingestion job]
    C --> D[Parse CSV or XLSX]
    D --> E[Validate and map columns]
    E --> F{Valid row?}
    F -->|Yes| G[Create review record]
    F -->|No| H[Store rejected row]
    G --> I[Create processing job]
    I --> J[Call AI/provider adapter]
    J --> K[Store sentiment and aspect results]
    K --> L[Update analytics and usage]
    K --> M[Evaluate notification rules]
    K --> N[Write audit event]
```

### Ingestion

The ingestion module separates source discovery, parsing, validation, and storage:

- `SourceType` identifies the origin, such as a file or external source.
- `DataSource` represents a configured source.
- `UploadedFile` tracks the uploaded artifact.
- `ColumnMapping` maps source columns to ReviewSense review fields.
- `IngestionJob` represents the ingestion lifecycle.
- `IngestionStatus` tracks job state.
- `RejectedRow` records invalid or non-importable input.

Provider-specific storage and parsers are isolated under `storage/minio`, `parser/csv`, and `parser/xlsx`.

### Processing

The processing module is responsible for asynchronous AI analysis:

- `ProcessingJob` groups reviews being analyzed.
- `ProcessingJobReview` links a job to reviews.
- `ProcessingStatus` represents the job lifecycle.
- `ProcessingError` captures failed analysis.
- `processing/client/ai` contains the AI provider adapter boundary.

## Review Analysis Model

The review domain stores both original review data and derived analysis:

- `Review` is the source review record.
- `ReviewAnalysis` contains aggregated or model-generated analysis.
- `AspectResult` associates an identified aspect with an analysis result.
- `SentimentLabel` defines the sentiment classification.

## Billing and Usage

Billing is separated from core review processing:

- `Plan` defines available subscription tiers.
- `Subscription` binds a tenant to a plan.
- `BillingInterval` and `SubscriptionStatus` describe billing lifecycle state.
- `Invoice`, `PaymentTransaction`, and `PaymentEvent` track payments.
- `PaymentStatus` represents transaction state.
- Provider implementations belong under `billing/provider`, while webhook handling belongs under `billing/webhook`.

Usage accounting records tenant consumption through `UsageRecord` and `UsageMetric`, enabling subscription and entitlements to be evaluated independently.

## Integrations and Notifications

`integrations` provides boundaries for third-party review platforms:

- Store provider configuration and credentials.
- Manage synchronization schedules.
- Receive and verify provider webhooks.
- Convert provider payloads into source reviews.

`notifications` evaluates `NotificationRule` records and creates `Notification` entries when a review or metric matches configured conditions.

`audit` records cross-cutting actions so security, billing, membership, ingestion, and processing changes remain traceable.

## Package and Class Ownership

```text
src/main/java/com/example/reviewsensebackend/
├── ReviewSenseBackendApplication.java
├── auth/                 # auth controller/service, refresh and recovery tokens
├── users/                # User, GlobalRole, user API DTOs
├── security/             # JWT, stateless filter chain and error handlers
├── tenants/              # Tenant and TenantStatus
├── memberships/          # Membership, Invitation, roles and invitation status
├── businesses/           # BusinessProfile
├── ingestion/             # sources, uploads, mappings, jobs and rejected rows
├── reviews/               # Review, ReviewAnalysis, AspectResult, sentiment
├── processing/            # processing jobs, job-review links, errors and status
├── integrations/          # providers, credentials, sync and webhooks
├── billing/               # plans, subscriptions, invoices and payment records
├── analytics/             # analytics provider adapters
├── notifications/         # notification rules, records and types
├── usage/                 # usage records and metrics
├── audit/                 # audit events
├── common/                # shared configuration, events, responses and tenancy
└── exception/             # cross-module exceptions
```

The package names intentionally split some UML sections into separate bounded contexts. For example, identity is split between `auth`, `users`, and `security`; tenant ownership is split between `tenants`, `memberships`, and `businesses`; and review analysis is split between `reviews` and `processing`. This keeps each module focused while preserving the relationships shown in the UML. Use the existing module folders rather than creating duplicate top-level packages.

Within each module, use the existing layer directories as needed:

```text
<module>/
├── controller/       # REST endpoints
├── dto/              # Request and response contracts
├── entity/           # JPA domain entities
├── repository/       # Persistence interfaces
├── service/          # Application and business logic
├── event/            # Domain events
├── exception/        # Module-specific errors
└── provider/         # External infrastructure adapters
```

Only create a layer directory when that module needs it. Empty placeholder directories are scaffolding, not separate services or deployable applications.

## Current Implementation Status

The repository currently contains:

- The Spring Boot application entry point.
- Maven dependencies for Web, Security, JPA, Validation, Actuator, PostgreSQL, H2, JWT, and Lombok.
- User and related identity/token JPA entities, including the user relationships in the UML.
- Registration, login, refresh-token rotation, logout, and a protected current-user endpoint.
- BCrypt password hashing, signed JWT access tokens, and stateless request authentication.
- A default local H2 profile and a PostgreSQL production profile.
- Empty class skeletons for most of the other domain types in the UML.
- Enum values matching the UML, including global/tenant roles, statuses, notification types, sentiment labels, and usage metrics.
- Authenticated password change with current-password verification and refresh-session revocation.
- Spring context and authentication/password-change flow tests.

Email verification and password-reset token entities remain modeled for the UML, but email verification and forgot-password recovery are not implemented. Other business modules remain scaffolding.

## Authentication API

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/auth/register` | Create an account |
| `POST` | `/api/v1/auth/login` | Authenticate and issue access/refresh tokens |
| `POST` | `/api/v1/auth/refresh` | Rotate a refresh token and issue a new token pair |
| `POST` | `/api/v1/auth/logout` | Revoke the supplied refresh token |
| `POST` | `/api/v1/auth/change-password` | Change password while authenticated; requires current password |
| `GET` | `/api/v1/users/me` | Return the authenticated user's profile; requires a Bearer access token |

Registration request:

```json
{
  "email": "you@example.com",
  "password": "a password with at least 12 characters",
  "fullName": "Your Name"
}
```

Login returns `accessToken`, `refreshToken`, and the user profile. Send the access token on protected routes:

```http
Authorization: Bearer <accessToken>
```

To change a password, send `POST /api/v1/auth/change-password` with the access token and this JSON body:

```json
{
  "currentPassword": "your-current-password",
  "newPassword": "your-new-password-at-least-12-characters"
}
```

It returns `204 No Content` when successful. The current password must be correct, and the new password must be at least 12 characters and differ from the current password. Existing refresh tokens are revoked, so log in again to get a new token pair. The access token used for the request remains valid until it expires (15 minutes).

The server stores only a SHA-256 hash of each refresh token. Refresh requests rotate the token; the previous token becomes invalid. Passwords are stored with BCrypt. The current development registration flow enables the account immediately.

## Prerequisites

- JDK 17 or newer
- Maven 3.9+ or the included Maven Wrapper
- PostgreSQL 13+ only when using the production profile

## Configuration

The default `dev` profile uses an in-memory H2 database and a development-only JWT signing secret, so authentication can be tried without installing PostgreSQL. H2 data is reset when the application stops. Never use the development secret outside local development.

For PostgreSQL, activate `prod` and provide credentials and a strong JWT secret (at least 32 characters) through environment variables:

```bash
SPRING_PROFILES_ACTIVE=prod \
DATABASE_URL=jdbc:postgresql://localhost:5432/reviewsense \
DATABASE_USERNAME=reviewsense \
DATABASE_PASSWORD='your-local-password' \
JWT_SECRET='a-long-random-secret-of-at-least-32-characters' \
./mvnw spring-boot:run
```

The production profile validates the schema; database migrations are not yet included.

## Build and Run

Use the Maven Wrapper:

```bash
./mvnw clean package
./mvnw spring-boot:run
```

On Windows:

```bat
mvnw.cmd clean package
mvnw.cmd spring-boot:run
```

Run tests:

```bash
./mvnw test
```

The default Spring Boot application context starts through:

```java
com.example.reviewsensebackend.ReviewSenseBackendApplication
```

Spring Boot Actuator is included, so actuator endpoints can be enabled through application configuration when needed.

## Development Guidelines

- Keep controllers thin; place use-case logic in services.
- Define request and response DTOs instead of exposing JPA entities in API contracts.
- Put external providers behind interfaces and adapters.
- Resolve and authorize the tenant for tenant-owned operations.
- Use domain events for asynchronous work and cross-module communication.
- Store timestamps as `Instant` and use UUIDs for externally visible identifiers.
- Validate request DTOs at the controller boundary and domain constraints near entities or services.
- Keep audit and usage events separate from core data mutations.
- Add focused tests for authentication, tenant authorization, ingestion, processing, billing, and notification rules.
