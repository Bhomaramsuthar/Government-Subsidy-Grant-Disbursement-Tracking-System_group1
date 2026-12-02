# SGDTS architecture

## Modules and request flow

React Router selects the workspace for the signed-in role. React Query manages API data and Axios sends the tab's bearer credential. Spring Security authenticates the session and checks route-level roles. Controllers validate request data and call transactional services, which enforce resource ownership, assignment, and workflow state. JPA repositories and analytics SQL read and write PostgreSQL. Flyway tracks versioned changes on top of the base schema. Maven tests use isolated H2 contexts with Hibernate-created tables.

| Module | Responsibility |
| --- | --- |
| `beneficiary`, `security` | Account registration and sessions, beneficiary profiles, jurisdiction directory, officer provisioning and scope |
| `scheme`, `application`, `eligibility` | Active schemes, draft and submission lifecycle, deterministic scoring, and assessment persistence |
| `verification` | Workflow routing, staff assignments, field evidence and reports, district decisions, sanctions, and independent finance validation |
| `disbursement`, `compliance`, `utilization` | Sanction-backed schedules, mandatory release gates, internal batches, and expenditure review |
| `documents` | Authorized content retrieval, validation, private storage, versioning, and review history |
| `notification`, `audit`, `analytics` | Recipient inboxes, operational history and correlation IDs, and scoped reports and exports |
| `config`, `common` | Authentication filters, request limits, health, validation errors, and response envelopes |

Submission persists eligibility and opens the configured verification workflow for eligible cases. Staff assign tasks to qualified officers within the case jurisdiction. Field reports feed district review where configured, followed by sanction and finance validation. The validated order supplies the plan amount. Activation reconciles stage totals and payment processing rechecks compliance before each release. Successful processing persists the result, disbursement, and initial utilization allocation together. The internal gateway simulates payment outcomes without any external settlement.

## Authentication and authorization

The backend issues random 256-bit opaque bearer credentials and stores their SHA-256 digests. It checks expiry, revocation, and current account status on each authenticated request. BCrypt uses cost 12. Missing accounts use a dummy BCrypt comparison to reduce timing differences in rejected logins. Password recovery stores a token digest with an expiry, serializes consumption with a database lock, and revokes sessions when the password changes. There are no JWT signing keys or refresh tokens. Browser credentials are scoped to a tab and survive reload. JavaScript can still read a tab's bearer token, so the frontend origin and its scripts are part of the trust boundary.

The security filter checks route roles. Application access services enforce beneficiary ownership and officer assignment, and analytics applies a server-derived jurisdiction scope. Administrator and auditor visibility is broad where explicitly allowed. Sanction and financial operations use their specific operational roles and assignment checks. Access decisions stay outside the cache because reassignment and suspension must affect subsequent requests.

The API uses explicit cross-origin allowlists and no credentialed CORS. CSRF is disabled for the stateless API because requests authenticate with an explicit bearer header. Configure HTTPS and a frontend-specific content security policy at the ingress. The backend sends a restrictive policy for API responses and denies framing. Keep secrets in server environment configuration and avoid Vite variables for anything private.

## Request limits

Limits apply to requests from one peer address to each endpoint group in a fixed 60-second window per backend process. Login allows 15, registration 10, password change and recovery together 10, application-document upload and replacement 30, analytics 60, admin 120, and notification operations 120. Exhausted groups return 429 with `Retry-After`. The table is capped at 10,000 address/group pairs. Forwarded headers are outside the filter's trust boundary. Behind a shared reverse proxy, configure per-client limits at the ingress and account for shared backend quotas. Distributed and account-level throttling remain open.

## Documents, transactions, and concurrency

Document access checks the application and category before content retrieval. Uploads validate file size, type, and signatures and generate random object keys. This validation is format screening. Legacy Office files and PDFs can contain active content, so downloadable evidence requires malware scanning for deployments that accept untrusted files. Supabase uses a private bucket over HTTPS, bounded reads, timeouts, and disabled redirects. Storage writes avoid automatic retry. On database rollback the application attempts to delete the uploaded object. Provider outages can leave an orphan, which requires operational reconciliation.

Application document metadata reads select the metadata columns and exclude the binary payload and storage key. Existing indexes support document listing by application and upload time. V18 indexes the beneficiary application queue by owner and creation time so PostgreSQL can retrieve the newest page in index order. Document replacement uses the existing group/version uniqueness constraint. Status transitions that span document access and review still require concurrency testing.

Payment operations reuse parent plan and batch row locks. The existing payment job and transaction constraints guard duplicate effects. Successful mock payment processing persists the payment transaction, job outcome, released stage, and utilization effects in the service transaction. The mock gateway has no external settlement side effect. Utilization percentages keep their decimal precision through serialization and retain the existing two-decimal rounding for per-record and summary calculations. Application submission, verification, reassignment, and compliance continue through their existing transactional services. Durable delivery and retries for every post-commit notice remain open.

## Performance and operations

Analytics uses database aggregation and indexes from earlier phases. High-volume lists use server-side pagination where supported. Document histories and some operational collections still return lists. The verification, application, scheme, and beneficiary controllers cap the audited page-size parameters at 100. Frontend route chunks defer workspace code until navigation. There is no shared cache or Redis dependency.

Existing notification inboxes maintain recipient read state and use event keys where applicable. Compliance and escalation schedulers report separate outcomes under correlation IDs. Overdue and reminder scans can still load whole collections and roll back a batch when a record fails. The correlation filter runs before Spring Security so rejections and MVC errors can be traced with the same response header. Actuator provides request metrics and health groups. Public health responses omit component details. Readiness checks the database, while liveness remains independent of the database. Authorized operators can inspect the operations group.

### Performance verification

On a disposable PostgreSQL 18 database with 50,000 synthetic applications, 5,000 belonged to the measured beneficiary. An `EXPLAIN (ANALYZE, BUFFERS)` of the first 20 rows ordered by creation time took 5.475 ms before V18 and 0.119 ms after V18. PostgreSQL replaced a bitmap scan of the 5,000 matches and a top-N sort with an ordered index scan that retrieved 20 rows. These are single local measurements for the row query. They exclude the page-count query, response serialization, and network time.

Vite's main application chunk decreased from 598.60 kB (151.44 kB gzip) in the previous build log to 65.10 kB (17.37 kB gzip) in the final Vite build. Shared and route chunks contribute separately to page loads.

To sample an environment, set `SGDTS_MEASURE_ORIGIN` and optionally `SGDTS_MEASURE_TOKEN` for the role being measured. Run `node scripts/measure-api.mjs /api/v1/applications /api/v1/notification-inbox` for a beneficiary, or `node scripts/measure-api.mjs /api/v1/audit/events /api/v1/analytics/report` for an administrator. The script issues sequential GETs, consumes each response, and reports status counts, the median, and the 95th percentile of ten samples after one warm-up. Use a disposable or approved environment and seed representative data to compare releases.

The local production-profile smoke test returned ten HTTP 200 responses per endpoint on a fresh PostgreSQL database. Measured median and p95 latencies were 27.79 and 36.79 ms for applications, 19.10 and 23.76 ms for the notification inbox, 19.98 and 29.41 ms for audit events, and 152.44 and 185.28 ms for the analytics report. The database contained setup records and minimal traffic.

## Local execution and database initialization

Use the backend image or executable JAR with the `prod` Spring profile. Supply `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` through deployment configuration. For a split-origin frontend, set `SGDTS_CORS_ALLOWED_ORIGINS` to the exact HTTPS origin list. Serve static frontend assets behind an HTTPS host with SPA routing and API forwarding or an explicit public API base URL. Set Supabase URL and service key only when using its private document bucket.

The historical Flyway migrations start at V3 and assume base tables already exist. For a clean database, run the consolidated PostgreSQL schema and baseline it at V19 once. The consolidated schema already includes the V4 evidence foreign key, for example. Replaying V4 against it fails on the existing constraint. For an existing pre-Flyway database, verify its actual schema revision before baselining. The `prod` profile enables Flyway and Hibernate validation. V19 includes the utilization table, amount bounds and initial allocation uniqueness. V18 adds the beneficiary application queue index.

Local verification passed all 194 Maven tests, including both Chrome workflows, and built the executable JAR and production frontend. Flyway applied V18 and V19 over a clean PostgreSQL V17 fixture. A separate clean database accepted the updated consolidated schema. In the production-profile smoke test, liveness and readiness returned `UP`, anonymous operations health returned 401, and administrator operations health showed the database as `UP`. With the disposable database stopped, readiness returned HTTP 503 and liveness stayed `UP`. The Docker build completed locally.

## Production-readiness checklist

| Area | Status | Evidence and remaining work |
| --- | --- | --- |
| Credential storage, expiry, and revocation | COMPLETE | Session digests and BCrypt are implemented. Existing tests exercise expiration, invalid credentials, and session boundaries. |
| Access control and jurisdiction | PARTIAL | Existing scope and role tests plus document content denial. Full endpoint and export authorization matrix still requires verification. |
| Secrets and browser handling | PARTIAL | Environment-backed production configuration and tab-scoped credentials. Full history and deployment-secret inventory still required. |
| CORS, API headers, and request errors | COMPLETE | Explicit origins, security headers, safe request errors, and response correlation IDs. Frontend-host headers remain deployment configuration. |
| File security | PARTIAL | Private storage, validation, download attachment, timeouts, and rollback cleanup. Malware scanning, storage reconciliation, and full file-size streaming remain open. |
| Abuse protection | PARTIAL | Per-instance, per-peer limits. Distributed and account-level protections remain open. |
| Payments, transactions, and concurrency | PARTIAL | Existing payment locks and retry rules. Application, compliance, and document race coverage remains incomplete. |
| Indexing, pagination, and query efficiency | PARTIAL | V18, metadata projections, and page caps. Additional N+1 and high-volume query analysis remains open. |
| Frontend performance | PARTIAL | Route splitting reduces startup bundle size. Browser latency under representative load remains unmeasured. |
| Scheduler and notification reliability | PARTIAL | Existing job instrumentation and notification deduplication. Bounded work and per-record recovery still need broader coverage. |
| Observability and health | PARTIAL | Actuator request metrics, correlation IDs, liveness, and database readiness. Storage health and alerting remain open. |
| Deployment and migrations | PARTIAL | Production profile, versioned V18 and V19 migrations, and non-root backend image. See verification results for the tested environment. |
| Dependency maintenance | PARTIAL | npm production advisory scan completed. Spring Boot still requires a verified upgrade to a fixed supported release. |
| Backup and restore | NOT IMPLEMENTED | Operational backups, restore drills, and recovery objectives remain deployment work. |
| JWT, refresh tokens, and Redis | NOT APPLICABLE | The current architecture uses database-backed sessions and no shared cache. |
