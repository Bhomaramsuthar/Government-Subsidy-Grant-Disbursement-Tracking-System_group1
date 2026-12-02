# Phase 13 QA checklist

- Run the existing backend, frontend, and browser checks to establish a baseline.
- Trace the persisted beneficiary-to-payment lifecycle and verify financial reconciliation and failure states.
- Review role, ownership, jurisdiction, document, audit, and notification boundaries.
- Compare frontend requests with backend mappings and inspect responsive primary workflows.
- Verify PostgreSQL schema and migrations, local container startup, and pagination.
- Record verified results and remaining gaps in the final quality gate.

## System status

**PARTIAL.** The persisted workflow has integration coverage across beneficiary intake, verification, sanction, financial validation, simulated payment, and beneficiary reporting. Release-wide browser, performance, and data-integrity coverage remains incomplete.

## End-to-end workflow

The beneficiary integration scenario registers and signs in a synthetic account, updates its profile, discovers an active scheme, uploads private evidence to a draft, and submits it. It checks the persisted reference number and eligibility score, idempotent retries of the same submission, and rejection of a second application for the same scheme. Staff assignment persists a reviewer and an audit event. Field verification reports and a district request for additional evidence lead to the beneficiary response and district recommendation. The scenario exercises sanction and finance validation through authenticated HTTP requests. After compliance clearance and simulated payment it reads back the transaction reference, processing timestamp, completed plan, and beneficiary-visible payment and utilization data.

The companion financial integration scenario checks a ₹100,000 schedule split across four stages, exact reconciliation, mandatory compliance, concurrent payment attempts, failed jobs and retries, analytics, and cumulative utilization bounds. It also checks the persisted audit events for release, payment failure, retry, success, and duplicate payment rejection.

## Security, documents, and jurisdiction

| Check | Status | Evidence and remaining work |
| --- | --- | --- |
| Authentication and account ownership | COMPLETE | Registration, login, password change and session revocation, access to owned profile and finance data, and cross-account denial are covered. |
| Roles and financial authorization | PARTIAL | Exercised beneficiary, district and admin sanction denials, beneficiary workspace denial, finance validation and immutable sanction amount, and selected audit and payment boundaries. Full role-by-endpoint inventory remains open. |
| Jurisdiction isolation and history | PARTIAL | The integration suite exercises case assignment, assignment audit, and cross-district operations denial. Full hierarchy and historical assignment coverage remains open. |
| Document access and sensitive data | PARTIAL | Private PDF access, upload validation and versioning tests, and cross-account denial are covered. Provider-backed storage, malware screening, and full review/version/browser coverage remain open. |
| Audit and notifications | PARTIAL | Persisted event attribution and correlation, recipient read state, and repeated overdue/escalation scans are covered. Complete event and payload review remains open. |
| Safe errors, secrets and rate limiting | PARTIAL | Existing tests cover selected authentication, authorization, conflict, and throttling responses. Repository history and all error envelopes were outside verified coverage. |
| Payment idempotency | COMPLETE | Duplicate processing, competing batch processors, failed-job retry, and one utilization allocation per released stage are covered. |

## Functional quality gate

| Area | Status | Evidence and remaining work |
| --- | --- | --- |
| Authentication, registration, schemes, submission and eligibility | COMPLETE | The integrated beneficiary and ineligible-application scenarios cover successful intake, reference assignment and eligibility outcomes. |
| Assignment, field verification and district review | PARTIAL | Assigned task access, reports and district clarification/recommendation are exercised. The integrated scenario uses manual assignments and selected service-level operations. |
| Sanction and finance | COMPLETE | Dedicated role, persisted amount, separate validation, immutable amount and historical review are covered. |
| Plans, payments and utilization | COMPLETE | Reconciliation, successful and failed releases, retries, completion, beneficiary visibility and cumulative bounds are covered. |
| Compliance and notifications | PARTIAL | Mandatory verification and waiver gates, overdue flags, and inbox deduplication are exercised. A complete failure and recipient matrix remains open. |
| Analytics, administration and audit | PARTIAL | Financial summaries and CSV, onboarding, jurisdiction registration, audit filtering and authorization have regression coverage. |
| API and UI completeness | PARTIAL | Primary beneficiary and historical order contracts have automated coverage. Full screen-by-screen and device-by-role validation remains open. |
| Performance | PARTIAL | Finance and application queues, inbox, audit, and analytics detail use server-side pages in tested paths. Representative load and database-query analysis remain open. |
| External settlement and deployment | NOT APPLICABLE | Local QA uses the internal payment simulator. PFMS, NPCI, APBS, banking settlement and deployment are outside this phase. |

## Documentation and demo

The README identifies all business roles, local setup, the two data modes, and the simulated payment boundary. The architecture document describes the request path, persistence and authorization boundaries, module responsibilities and schema initialization.

In Backend Mode, demonstrate with a disposable database and synthetic beneficiary, an active scheme with criteria and routing, and separate administrator, field, district, sanction and finance accounts in the same configured jurisdiction. Submit an application with evidence, assign and review it, record its sanction, validate it in finance, and schedule the tranches. Demonstrate a blocked readiness attempt before mandatory compliance is cleared, then process a simulated batch and open the beneficiary tracker, analytics and audit trail. Demo Mode can show the bundled sample screens without creating persisted cases.

## Build and test evidence

| Verification | Status | Result |
| --- | --- | --- |
| Backend unit, integration, security and browser tests | COMPLETE | 194 tests with zero failures, errors, or skips. The full run enabled both Chrome workflows. A separate rerun of the updated beneficiary/admin browser scenario passed after the final scheme changes. |
| Backend package | COMPLETE | Spring Boot produced the executable JAR from a fresh copy of the source and POM in `target/phase13-package-work`. Windows held the usual target JAR open during the full Maven run, preventing its repackage step there. |
| Frontend production build and types | COMPLETE | `npm run build` passed with TypeScript and Vite. |
| Frontend lint | PARTIAL | `npm run lint` finished with 163 warnings and no errors. Existing unused code and React hook warnings remain. |
| Browser keyboard and responsive checks | PARTIAL | Chrome verified focus entry, Tab, Escape and focus restoration for the scheme dialog at 1280, 768 and 390 px. It also verified the inline API validation error and draft-only controls after deactivation. The two browser scenarios cover selected beneficiary, admin, sanction and finance screens. |
| PostgreSQL bootstrap and migration | COMPLETE | Fresh consolidated schema initialized and started at the V19 baseline on PostgreSQL 16. A separate V17 fixture migrated through V18 and V19. The database exposes the one-open-plan, payment-stage and payment-reference uniqueness controls, initial allocation uniqueness, and utilization amount bounds. |
| Fresh Docker image build | FAILED | The local Docker daemon could not resolve the Temurin base image because its HTTPS registry request received a plain HTTP response. |
| Local container startup | COMPLETE | Copied the newly packaged JAR into the cached runtime container. Flyway validated the existing history with baseline overrides absent, and readiness returned `UP`. |

## Performance smoke check

Ten measured GETs per endpoint, after one warm-up, returned HTTP 200 from the local container. The database held setup records and minimal traffic. These figures include HTTP transfer and serve as a local smoke check.

| Endpoint | Median | p95 |
| --- | ---: | ---: |
| Admin dashboard metrics | 32.65 ms | 42.06 ms |
| Application list | 30.77 ms | 35.64 ms |
| Notification inbox | 28.32 ms | 41.42 ms |
| Audit events | 37.71 ms | 43.45 ms |
| Analytics report | 107.77 ms | 148.70 ms |
| Account list | 23.40 ms | 26.02 ms |

The list requests used a page size of 20. Payment and assignment integration tests exercise server-side scope and list filters. Document authorization and content retrieval were exercised in the lifecycle test. Representative document throughput, concurrent API load, and query plans across all surfaces remain open.

## Changes verified during QA

- Extended the persisted lifecycle scenario to assert upload before submission, application reference and score persistence, assignment audit, authenticated sanction and finance boundaries, and persisted payment metadata.
- The scheme workspace now shows list and save errors, and keeps draft-only edit actions off inactive rows. Shared dialogs announce their title, contain keyboard focus, and restore focus after dismissal.
- Corrected the local PostgreSQL bootstrap instructions. The consolidated SQL is a V19 schema. A trial baseline at V2 reached V4 and failed on the evidence foreign key already present in the consolidated schema.
