# Government Subsidy & Grant Disbursement Tracking System (SGDTS)

A full-stack system for administering subsidy schemes, evaluating applications, and tracking approvals, simulated disbursements, compliance, and use of funds. The internal payment processor simulates settlement and records the result locally. It has no connection to PFMS, NPCI, APBS, or bank payment gateways.

See [Architecture](ARCHITECTURE.md) for module boundaries and [Phase 13 QA](PHASE_13_QA.md) for verification results.

> [!NOTE]
> 📄 **Mentor Presentation & Evaluation Guide**: A comprehensive, publication-quality presentation guide and viva Q&A document is available at [`SGDTS_Project_Presentation_Guide.pdf`](SGDTS_Project_Presentation_Guide.pdf).

---

## 🏛️ System Overview

SGDTS provides transparent, auditable, and rule-governed welfare entitlement delivery across central and state welfare programs. It bridges public citizen enrollment with back-office verification authorities and financial disbursement pipelines.

```
┌────────────────────────────────────────────────────────────────────────┐
│                        Citizen / Beneficiary                           │
│  - Browse Subsidy Schemes                                              │
│  - Multi-Step Dynamic Application Wizard                               │
│  - Real-Time Lifecycle Tracker (Audit Timeline & Scorecard)            │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │
                                   ▼
┌────────────────────────────────────────────────────────────────────────┐
│                     SGDTS Backend Engine (Spring Boot 3)               │
│  ├── Scheme Management (Envelopes, Criteria Matrix, Routing Rules)     │
│  ├── Rule-Based Deterministic Scoring Engine (Normalized 0–100%)       │
│  ├── Multi-Stage Verification Pipeline (Separation of Duties Policy)   │
│  ├── Sanctioned disbursement plans, tranches & payment batch controls  │
│  ├── Beneficiary evidence storage and compliance gates                 │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │
                                   ▼
┌────────────────────────────────────────────────────────────────────────┐
│                        Verification Authorities                        │
│  - Officer Review Docket & 72-Hour SLA Queue                           │
│  - Stage-routed approval / rejection / return / escalation              │
│  - Officer-specific queues and decision histories                      │
│  - Administrative Auditing & Governance Telemetry                      │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 📦 Architecture & Repository Structure

```
Government-Subsidy-Grant-Disbursement-Tracking-System_group1/
├── src/                                  # Spring Boot 3 Backend (Java 21)
│   ├── main/java/com/sgdts/sgdts/
│   │   ├── application/                  # Grant claims, lifecycle events & coordinator
│   │   ├── beneficiary/                  # Citizen profile registry & verification
│   │   ├── common/                       # Global exceptions, ApiResponse & PagedResponse
│   │   ├── config/                       # SecurityConfig (CORS), AppConfig
│   │   ├── documents/                    # Application attachments stored in PostgreSQL
│   │   ├── disbursement/                 # Plans, stages, batches & supplementary sanctions
│   │   ├── eligibility/                  # Deterministic scoring engine & assessments
│   │   ├── notification/                 # Beneficiary decision notices
│   │   ├── scheme/                       # Scheme policy, criteria builder & routing rules
│   │   └── verification/                 # Stage routing, officer queues, history & SLA
│   └── main/resources/
│       ├── application.properties        # Supabase / PostgreSQL datasource config
│       └── schema-supabase.sql           # Complete DDL schema & initial seed data
├── frontend/                             # React 19 + TypeScript + Vite Frontend
│   ├── src/
│   │   ├── api/                          # Axios API clients for all backend endpoints
│   │   ├── components/                   # UI components (shadcn/ui style), layouts & topbars
│   │   ├── context/                      # AuthContext & Demo Role Switcher
│   │   ├── pages/
│   │   │   ├── admin/                    # Admin Dashboard, Schemes, Beneficiaries, Audits
│   │   │   ├── beneficiary/              # Citizen Portal, Wizard, Tracker, Profile
│   │   │   └── officer/                  # Officer Queue, Decision Modal, Review History
│   │   ├── router/                       # React Router v7 routes
│   │   └── types/                        # TypeScript DTOs matching backend models
│   ├── package.json
│   └── vite.config.ts
├── .env.example                          # Environment variable template for Supabase
├── pom.xml                               # Maven project descriptor
└── README.md
```

---

## 👥 User Roles & Capabilities

| Role | Route | Key Capabilities |
|---|---|---|
| **Administrator** | `/admin/*` | Manage schemes, accounts and jurisdictions, assign workflow tasks, and inspect audit and financial activity. |
| **Beneficiary** | `/beneficiary/*` | Maintain a profile, browse schemes, submit applications and evidence, answer clarification requests, and track payments and utilization. |
| **Field Officer** | `/officer/*` | Review intake and coordinate permitted field assignments. |
| **Field Verification Officer** | `/officer/*` | Record visits, check evidence, and submit reports for assigned cases. |
| **District Officer** | `/officer/*` | Review field reports and record district recommendations for assigned cases. |
| **Sanctioning Officer** | `/officer/*` | Record sanction decisions and approved amounts within the applicable authority. |
| **Finance Officer** | `/officer/*` | Validate the recorded sanction, manage reconciled plans, and execute internal simulated batches. |
| **Auditor** | `/admin/reports`, `/admin/audit` | Inspect permitted reports and audit events with read-only business access. |

### Verification routing

Operational work uses authenticated accounts and persistent officer profiles. Administrators create an account, register its officer type and jurisdiction profile, then assign workflow tasks. A Field Officer can coordinate a field verification assignment to an active Field Verification Officer in the same configured state/district profile; transfers require a reason and are audited. Field Verification Officers record visits, complete the scheme checklist, upload evidence, and submit versioned reports. District Officers review reports and record reasoned recommendations; their decisions do not replace the separate sanctioning authority decision. Senior and Finance stage decisions remain role-restricted. Queue identity is derived from the validated server session; supplying an officer ID in queue query parameters is rejected. Demo role switching remains a local demonstration feature and is not backend authentication.

The application resolves case jurisdiction from the configured directory. The directory supports state or territory, district, sub-district, block and local-area records. Assignment checks officer role, availability, and jurisdiction. Staff coordinate assignments through the verification workspace. Notifications are persisted in the in-app inbox, which the frontend polls.

### Beneficiary evidence

Applicants can attach JPG/JPEG, PNG, PDF, TXT, DOC, and DOCX files in the application wizard or tracker. Uploads are limited to 10 MB per file. The API checks access before serving evidence and supports version and review history. Content uses PostgreSQL by default, with an optional private Supabase bucket.

### From sanction to utilization

Finance validates the recorded sanction amount before opening a disbursement plan. The stage amounts must reconcile exactly to the sanction at activation. Mandatory compliance must be verified or waived before release. A successful simulated batch records a transaction reference, releases the tranche, creates its utilization allocation, and completes the plan when all stages are disbursed. Beneficiaries can see their own results. Analytics aggregates persisted figures, and the operational audit records attributed workflow actions.

---

## 🚀 Getting Started

### Prerequisites
- **Java 21** or higher
- **Node.js 20.19+** & **npm 9+** (required by the current Vite toolchain)
- **PostgreSQL 14+** (Local or [Supabase](https://supabase.com))

---

### 1. Database Setup (Supabase or PostgreSQL)

#### Option A: Supabase (Recommended)
1. In your **Supabase Dashboard**, navigate to **Project Settings** $\rightarrow$ **Database**.
2. Copy your **JDBC Connection URL** (Port `6543` for Pooler, or Port `5432` for Direct).
3. Open the Supabase **SQL Editor**, paste the contents of [`src/main/resources/schema-supabase.sql`](src/main/resources/schema-supabase.sql), and click **Run**.

#### Option B: Local PostgreSQL
```sql
CREATE DATABASE sgdts;
CREATE USER sgdts WITH PASSWORD 'changeme';
GRANT ALL PRIVILEGES ON DATABASE sgdts TO sgdts;
```

---

### 2. Backend Setup (Spring Boot)

Set `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` for the backend. For the one-command launcher, create a private project-root `.env` file from `.env.example` and set the values for your database:

```powershell
Copy-Item .env.example .env
```

Then edit `.env` and set these values:

```dotenv
DB_URL=jdbc:postgresql://localhost:5432/sgdts
DB_USERNAME=postgres
DB_PASSWORD=<local-database-password>
```

To run the backend directly, set the same variables in the terminal before starting Maven:

```powershell
.\mvnw.cmd spring-boot:run
```

For a local run with the `prod` profile against a fresh database initialized from `schema-supabase.sql`, enable Flyway and set `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true` and `SPRING_FLYWAY_BASELINE_VERSION=20` for the first startup. The consolidated schema already includes changes through V20. Remove both baseline overrides after Flyway records the baseline. For an existing database with a Flyway history, keep that history and run with the default validation settings.

Set `SGDTS_AADHAAR_HMAC_KEY` to a stable secret of at least 32 characters before registering beneficiaries. The backend stores only a keyed fingerprint for duplicate detection; the raw Aadhaar number is not returned or persisted.

The Spring Boot backend will start on **`http://localhost:8080`**. Spring Boot DevTools is included for development restarts.

---

### 3. Frontend Setup (React + Vite)

In a separate terminal:

```bash
cd frontend
npm install
npm run dev
```

Open **`http://localhost:5173`** in your browser.

- All `/api/*` network requests are automatically proxied to `http://localhost:8080`.
- **Demo Mode** uses controlled, synthetic fixtures in the frontend. Use the Demo Mode controls to browse the sample workspaces and switch demo roles. Sample grants and payment values represent demonstrations.
- **Backend Mode** signs in through Spring Boot and uses the persisted PostgreSQL data for the current account. Use it for an end-to-end demonstration of registration, assignment, finance validation, simulated payment, and audit.

### One-command live development (Windows)

From the `frontend` directory, start the full development stack once:

```powershell
npm run dev:stack
```

Use this instead of starting the backend and frontend separately. The launcher reads the project-root `.env` file and passes those variables to Spring Boot. Without a configured database, the backend falls back to `localhost:5432/sgdts` and will remain offline if local PostgreSQL is not running. Stop existing processes using ports 5173 or 8080 first. Keep the launcher terminal open while developing. Vite hot-reloads frontend edits. Java/resource edits are watched, compiled without running tests, then picked up by Spring Boot DevTools. Refresh the browser after a backend restart to load the new API behavior. Stop both services with `Ctrl+C` in that terminal.

This watcher is for local development only. It compiles application sources, not tests; run the test suite separately before committing.

---

## 🔌 API Endpoints Summary

| Endpoint | Method | Description |
|---|---|---|
| `/api/v1/schemes` | GET, POST | List and author subsidy schemes |
| `/api/v1/schemes/{id}` | GET, PUT | Retrieve and update scheme configuration |
| `/api/v1/schemes/{id}/criteria` | GET, PUT | Manage eligibility criteria matrix |
| `/api/v1/schemes/{id}/routing-rules` | GET, PUT | Manage verification routing stages |
| `/api/v1/schemes/{id}/activate` | POST | Activate scheme for enrollment |
| `/api/v1/schemes/{id}/deactivate` | POST | Deactivate scheme |
| `/api/v1/beneficiaries` | GET, POST | List and enroll citizen beneficiaries |
| `/api/v1/beneficiaries/{id}` | GET, PUT | Retrieve and update citizen profile |
| `/api/v1/applications` | GET, POST | List claims and create draft applications |
| `/api/v1/applications/{id}` | GET, PUT | View and update draft application |
| `/api/v1/applications/{id}/submit` | POST | Submit application (triggers auto-scoring) |
| `/api/v1/applications/{id}/cancel` | POST | Withdraw / cancel application |
| `/api/v1/applications/{id}/eligibility-assessment` | GET, POST | Retrieve or trigger scoring assessment |
| `/api/v1/applications/{id}/workflow` | GET | Retrieve full verification workflow audit trail |
| `/api/v1/applications/{id}/documents` | GET, POST | List or upload application evidence (multipart form) |
| `/api/v1/applications/{id}/documents/{documentId}/content` | GET | View an uploaded file |
| `/api/v1/applications/{id}/documents/{documentId}/versions` | GET, POST | List retained versions or upload a replacement version |
| `/api/v1/applications/{id}/documents/{documentId}/review` | POST | Record an authorized document review decision |
| `/api/v1/applications/{id}/documents/{documentId}/review-history` | GET | Read review history within the authorized case scope |
| `/api/v1/schemes/{id}/compliance-requirements` | GET, PUT | Read or publish versioned scheme compliance rules |
| `/api/v1/compliance/review-queue` | GET | Read compliance items for assigned officer applications |
| `/api/v1/compliance/{id}/submit` | POST | Submit beneficiary compliance evidence |
| `/api/v1/compliance/{id}/verify` | POST | Verify or reject compliance as an assigned officer |
| `/api/v1/compliance/requirements` | GET | Paginated administrator/auditor compliance register |
| `/api/v1/compliance/reminder-logs` | GET | Paginated reminder generation and delivery status |
| `/api/v1/non-compliance` | GET | Paginated administrator/auditor flag register |
| `/api/v1/audit/events` | GET | Paginated append-only audit history for authorized oversight roles |
| `/api/v1/auth/login` | POST | Public login; returns a session token |
| `/api/v1/verification/tasks` | GET | Authenticated officer queue; identity comes from session |
| `/api/v1/verification/history` | GET | Authenticated officer's assigned task history |
| `/api/v1/verification/tasks/{taskId}/decisions` | POST | Record official determination |
| `/api/v1/verification/tasks/{taskId}/reassign` | POST | Assign/reassign an eligible task with a reason |
| `/api/v1/admin/officer-profiles` | GET, POST | Administer officer roles and jurisdiction profiles |
| `/api/v1/officer/workspace/tasks` | GET | Search and page through the authenticated officer's queue |
| `/api/v1/officer/workspace/tasks/{taskId}` | GET | Load the assigned-case dossier, evidence, reports and audit history |
| `/api/v1/officer/workspace/tasks/{taskId}/visits` | POST | Record a field visit |
| `/api/v1/officer/workspace/tasks/{taskId}/evidence` | POST | Upload assigned-case evidence (multipart; 10 MB limit) |
| `/api/v1/officer/workspace/tasks/{taskId}/reports` | POST | Submit immutable/versioned field report |
| `/api/v1/officer/workspace/tasks/{taskId}/district-decisions` | POST | Record a district recommendation or follow-up action |
| `/api/v1/officer/notifications` | GET | Read persistent notifications for the signed-in officer |
| `/api/v1/disbursement-plans/{id}/next-disbursement` | POST | Record a supplementary sanction and schedule a tranche |

Disbursement actions create internal plans, stages, batches, and payment instructions. No external PFMS/bank settlement connector is configured.

---

## 🧪 Testing & Verification

The automated suite covers backend services, controllers, integrations, eligibility, compliance, verification, disbursement, authenticated session boundaries, officer task isolation, evidence upload/download, report history, checklist/visit requirements, and district review progression. Officer workspace tables are in `src/main/resources/db/migration/V3__officer_workspaces.sql`; the consolidated Supabase setup is `src/main/resources/schema-supabase.sql`. Flyway is disabled by default (`SPRING_FLYWAY_ENABLED=false`), while local development defaults Hibernate schema management to `update`; production schema rollout should explicitly apply reviewed SQL migrations and use `SPRING_JPA_HIBERNATE_DDL_AUTO=validate`.

### Secure documents, compliance, reminders, and audit

Application evidence accepts PDF, JPG/JPEG, PNG, DOC, DOCX, and UTF-8 TXT files up to 10 MB. The backend checks filename, declared type, file signature, checksum, and size; it retains prior versions and exposes content only through an authenticated, authorized streaming endpoint. The local/default storage provider keeps content in the private PostgreSQL `bytea` column.

To use Supabase Storage, create a **private** bucket (default name `sgdts-private-documents`) and configure the backend environment only:

```powershell
$env:SUPABASE_URL="https://<project-ref>.supabase.co"
$env:SUPABASE_STORAGE_SERVICE_KEY="<server-only service role key>"
$env:SUPABASE_DOCUMENT_BUCKET="sgdts-private-documents"
```

Never put the Storage service key in frontend variables or commit it. Keep the bucket private; the server streams each file only after checking the authenticated user, application ownership/assignment, role, and financial-document category. No public or permanent file URLs are generated. Malware scanning is not configured by this phase, so production rollout must add an approved antivirus/content-scanning service before accepting untrusted public uploads.

For date-based compliance scheduling, `SGDTS_COMPLIANCE_TIME_ZONE` defaults to `Asia/Kolkata`; `SGDTS_COMPLIANCE_INTERVAL_MS` defaults to 3,600,000 ms. Reminders are persisted to the in-app notification queue. External SMS/email delivery is not configured and queued reminders are not represented as delivered.

The reviewed PostgreSQL migration is `src/main/resources/db/migration/V4__secure_documents_compliance_audit.sql`; the consolidated Supabase setup script is `src/main/resources/schema-supabase.sql`. Flyway remains disabled by default (`SPRING_FLYWAY_ENABLED=false`), so apply V4 through your controlled database migration process before deploying this version. Do not point the application at production with Hibernate `ddl-auto=update`; use a reviewed migration and `SPRING_JPA_HIBERNATE_DDL_AUTO=validate`.

Backend management APIs include paginated administrator/auditor views at `/api/v1/compliance/requirements`, `/api/v1/non-compliance`, and `/api/v1/compliance/reminder-logs`, plus `/api/v1/audit/events`. Scheme compliance rules are versioned at `/api/v1/schemes/{schemeId}/compliance-requirements`; previously submitted applications retain their configuration version.

An assigned officer can approve a document-backed requirement after verifying its current evidence version. Approval or rejection creates an entry in the owning beneficiary's inbox. The stage readiness check matches every mandatory configured item to a verified or explicitly waived application record. A missing item keeps the stage on hold.

The scheduler retries failed inbox entries in batches of 100. The V4 migration also revokes direct access to Phase 5 records from the Supabase browser roles. The backend needs a database account with the required table privileges. The authenticated evidence workflow and inbox regression test is in `OfficerWorkspaceIntegrationTest`.

### Historical sanction orders

In backend mode, open **Administrator → Verification Control → Historical sanction orders**. Refer an approved case to a registered sanctioning officer. In the officer workspace, enter the reference, authority, date and amount from the original order. Where a plan already exists, the backend checks its original amount after subtracting supplementary sanctions.

Return to **Inspect assignments** to assign the finance task to a different officer. Validation of an existing plan records reconciliation and preserves the original plan and workflow completion date. **Print / save PDF** prints the order alone. The V6 migration follows V5 and adds a marker for historical tasks and attribution for transcribed orders.

For the optional Chrome regression, build the frontend, set `PLAYWRIGHT_MODULE` to an installed Playwright module and `CHROME_BINARY` to the browser executable, then run `.\mvnw.cmd "-Dsgdts.browser=true" "-Dtest=HistoricalOrderBrowserTest" test`. The browser uses a loopback Spring server, an in-memory test database and disposable accounts.

### Run Backend Tests
```bash
.\mvnw.cmd clean test
```

### Build Frontend Production Bundle
```bash
cd frontend
npm run build
```

---

## 📄 License
This project is developed under the Government Direct Benefit Transfer and Welfare Administration framework.


## Phase 8 analytics and reporting

Administrators and auditors can open **Reports & Analytics** in the administration workspace. District, sanctioning, and finance officers can open the same report from their workspace. District access requires an active officer profile and a configured district mapping. Sanctioning and finance reports cover assigned cases at the corresponding workflow stage. Officer workload is administrator-only. Finance detail records use the same assigned-case scope as the report.

Apply `V10__analytics_indexes.sql` after the Phase 7 migrations, or use the consolidated Supabase schema for a fresh installation. Populate `analytics_jurisdictions` from your authorized district directory. Each row maps an officer profile's `state_code` and `district_code` to the corresponding `state_name` and `district_name` stored on beneficiary profiles. Matching ignores case and surrounding spaces. Unmapped or ambiguous district profiles are denied access. Review the mapping when jurisdiction labels change.

- Both date inputs are inclusive calendar days in the application's reporting timezone (Asia/Kolkata by default). Reports group applications by their submission date, falling back to creation for unsubmitted applications. Financial, compliance, and audit outcomes describe that cohort's current persisted records. A monthly approval count is the number of applications submitted that month that are currently approved.
- Approval and rejection rates divide current approved or rejected applications by submitted applications. Average application processing time uses elapsed hours from submission to the recorded senior approval or rejection decision. Pending ageing uses elapsed time since submission. Stage outcomes count distinct applications with a recorded task for that stage and count completed or approved tasks within the same cohort.
- Sanctioned funds sum original approved orders and separately recorded supplementary sanctions. The average original sanction uses original orders only. Disbursed funds sum successfully released tranches. Payment-job success and failure reflect the latest stored job status, and batch counts count distinct batches represented in the report scope. A released tranche without a successful job can represent a legacy release.
- Disbursement-ready funds sum ready tranches on active plans. Pending disbursement sums allocated, unreleased, uncancelled tranches on uncancelled plans. Utilized funds sum verified expenditure entries. The remaining balance is disbursed minus utilized, and utilization percentage divides utilized by disbursed. A zero denominator returns 0.00%.
- Compliance is overdue when marked overdue or past the due date and still open. Requirement resolution counts verified requirements out of all requirements. Flag resolution counts resolved flags out of all flags. The severity distribution covers open and under-review flags. Resolution times use the elapsed hours from creation to the recorded verification or resolution.
- Officer workloads reflect current task assignments. Reassignment and escalation counts describe the history of tasks currently assigned to that officer. SLA compliance divides on-time completed tasks by completed tasks with a deadline and completion timestamp.

The server generates CSV from the same aggregates and scope as the dashboard. The detail endpoint pages compliance requirements, original sanction orders, and disbursement tranches. Regional drill-down currently ends at district because applications do not persist a sub-district, block, or local body. Beneficiary category is also absent from the profile model.

## Phase 9 beneficiary portal

### Run the portal

1. Apply migrations V11 through V14 in order after V10 on existing databases. For a new database, use the consolidated `schema-supabase.sql`. Use `SPRING_JPA_HIBERNATE_DDL_AUTO=validate` with the reviewed schema on deployment.
2. Populate `analytics_jurisdictions` with state and district codes and labels from your authorized directory. Registration requires a valid state and district pair. Previously saved addresses remain editable for other fields until the beneficiary changes jurisdiction.
3. Start Spring Boot using the database and document storage configuration above. Start Vite from `frontend` with `npm run dev`. Open `/register` to create a beneficiary account or sign in at `/login`.
4. To enable recovery, configure Spring Mail (`SPRING_MAIL_HOST`, port, credentials, and SMTP TLS as required), set `SGDTS_AUTH_RECOVERY_FROM` to the sender address, and set `SGDTS_AUTH_RECOVERY_PAGE` to the public HTTPS URL of `/recover-password`. The portal shows recovery as unavailable when mail or the reset page is unconfigured. Reset links expire in 30 minutes and can be used once.
5. Use the existing district/sanction review actions to issue clarification or document requests. Enter beneficiary-facing instructions separately from internal findings. Administrators can review and resolve support tickets at `/admin/support`.

### Beneficiary API changes

| Method and resource under `/api/v1` | Purpose |
| --- | --- |
| `POST /auth/register`, `POST /auth/password` | Register a beneficiary and change the signed-in beneficiary password |
| `GET /auth/recovery`, `POST /auth/recovery/request`, `POST /auth/recovery/reset` | Discover recovery availability and request or redeem a reset link |
| `GET /jurisdictions` | List valid state and district pairs |
| `GET /beneficiaries/me/dashboard` | Get authenticated beneficiary totals |
| `GET /applications/{id}/timeline`, `GET /applications/{id}/beneficiary-finance` | Get persisted workflow events and read-only financial information |
| `GET /applications/{id}/clarifications`, `POST /applications/{id}/clarifications/{requestId}/response` | Read requests and submit an owned response |
| `GET /applications/{id}/compliance-history` | Read submitted evidence and decisions from the existing audit history |
| `GET /notifications`, `GET /notifications/{id}`, `PATCH /notifications/{id}/read` | View and acknowledge notices from the existing notification service |
| `GET /support-tickets`, `POST /support-tickets`, `POST /support-tickets/{id}/resolve`, `GET /support-tickets/{id}/evidence` | Submit and track tickets, and let administrators download ticket evidence and resolve cases |

The portal also uses the existing login, logout, profile, scheme search, draft, submission, private document, compliance and utilization endpoints. Drafts retain application answers. Submission is synchronized per beneficiary and is idempotent for an already submitted application. The finance projection distinguishes successful internal simulator jobs from scheduled and ready stages. Legacy release-only stages display a recorded release status.

The current scheme model provides name, description, grant limits and eligibility criteria. A dedicated application-window, scheme category, beneficiary type, service-area entitlement and required-at-submission document catalog are not configured in this model. The portal evaluates eligibility through the existing backend after submission. The jurisdiction directory supports state and district. The profile does not store finer jurisdiction codes, gender or PIN code. Existing activation rules consider a newly registered beneficiary active and do not use identity or email attestation. A recovery email verifies control of the link for password reset.

Run the persisted backend scenario with `mvn -Dtest=BeneficiaryPortalIntegrationTest test`. To run the Chrome navigation test, build the frontend first, set `CHROME_BINARY` to the Chrome executable path, then run `mvn -Dsgdts.beneficiary.browser=true -Dtest=BeneficiaryPortalBrowserTest test` with Node 22 or later.

### Phase 9 file inventory

Backend source paths are relative to `src/main/java/com/sgdts/sgdts`.

| Package | Added or updated files |
| --- | --- |
| `application` | `ApplicationController.java`, `ApplicationRepository.java`, `ApplicationService.java`, `dto/ApplicationResponse.java`, `dto/CreateApplicationRequest.java`, `dto/UpdateApplicationRequest.java` |
| `beneficiary` | `BeneficiaryController.java`, `BeneficiaryRepository.java`, `BeneficiaryService.java`, `BeneficiaryDashboardController.java`, `BeneficiaryFinanceController.java`, `BeneficiaryTimelineController.java`, `JurisdictionDirectory.java`, `JurisdictionDirectoryController.java`, `SupportTicket.java`, `SupportTicketController.java`, `SupportTicketRepository.java`, `dto/BeneficiaryResponse.java`, `dto/RegisterBeneficiaryRequest.java`, `dto/UpdateBeneficiaryRequest.java` |
| `security` and `config` | `ApplicationAccessService.java`, `AuthController.java`, `AuthService.java`, `BeneficiaryRegistrationController.java`, `PasswordRecoveryController.java`, `PasswordRecoveryService.java`, `UserAccount.java`, `UserAccountRepository.java`, `UserSession.java`, `UserSessionRepository.java`, `SecurityConfig.java` |
| `scheme` and `eligibility` | `SchemeController.java`, `SchemeRepository.java`, `SchemeService.java`, `EligibilityController.java` |
| `documents` and `notification` | `ApplicationDocumentController.java`, `ApplicationDocumentResponse.java`, `ApplicationDocumentService.java`, `BeneficiaryNotification.java`, `BeneficiaryNotificationController.java`, `BeneficiaryNotificationService.java` |
| `compliance`, `audit`, `disbursement` and `utilization` | `BeneficiaryComplianceHistoryController.java`, `ComplianceController.java`, `ComplianceRequirementRepository.java`, `OperationalAuditRepository.java`, `PaymentBatchService.java`, `PaymentJobRepository.java`, `FundUtilizationController.java`, `FundUtilizationRepository.java` |
| `verification` | `BeneficiaryClarification.java`, `BeneficiaryClarificationController.java`, `BeneficiaryClarificationRepository.java`, `BeneficiaryClarificationService.java`, `OfficerWorkspaceService.java`, `SanctionController.java`, `SanctionOrderRepository.java`, `SanctionService.java`, `dto/OfficerWorkspaceDtos.java` |

Frontend source paths are relative to `frontend/src`.

| Area | Added or updated files |
| --- | --- |
| Authentication, layout and routes | `pages/auth/SignInPage.tsx`, `pages/auth/RegistrationPage.tsx`, `pages/auth/PasswordRecoveryPage.tsx`, `context/AuthContext.tsx`, `components/layout/AppLayout.tsx`, `components/layout/Sidebar.tsx`, `router/AppRouter.tsx` |
| Beneficiary screens | `ApplicationClarifications.tsx`, `ApplicationFinance.tsx`, `ApplicationTimeline.tsx`, `ApplicationTracker.tsx`, `ApplicationWizard.tsx`, `BeneficiaryDashboard.tsx`, `BeneficiaryProfile.tsx`, `BrowseSchemes.tsx`, `DocumentVersions.tsx`, `JurisdictionFields.tsx`, `MyApplications.tsx`, `NotificationCenter.tsx`, `PasswordChange.tsx`, `SchemeDetails.tsx`, `SupportWorkspace.tsx` under `pages/beneficiary` |
| Officer screens, API clients and types | `pages/officer/OfficerTaskWorkspace.tsx`, `pages/officer/SanctionReview.tsx`, `pages/officer/UtilizationWorkspace.tsx`, `api/applicationDocuments.ts`, `api/clarifications.ts`, `api/notifications.ts`, `api/officerWorkspace.ts`, `api/schemes.ts`, `types/application.ts`, `types/beneficiary.ts` |

Database changes are in V11 (notification read state), V12 (clarifications), V13 (account/session schema and reset state) and V14 (support tickets), alongside the consolidated schema. The test additions are `BeneficiaryPortalIntegrationTest.java`, `BeneficiaryPortalBrowserTest.java` and `scripts/test-beneficiary-browser.cjs`. The application, authentication, document and payment unit tests were updated for the new request and authorization behavior.

## Phase 10 administration

In Backend Mode, administrators use **Users and Officers** to provision and manage accounts, **Jurisdictions** to register or deactivate districts, **Verification** to assign cases, **System Settings** to inspect effective deployment values, and **Operational Audit Trail** to review changes. The dashboard reads persisted account, workflow and compliance counts. Auditors retain read-only activity access. Sanction decisions and financial execution still require the dedicated operational roles.

An officer account starts in `PENDING_ACTIVATION`. Choose email delivery to send a one-time password setup link, or supply an initial password and deliver it through an approved secure channel. An emailed invitation expires after 24 hours and must be redeemed before administrative activation. Resending invalidates the earlier link. An administrator can activate, suspend and reactivate the account. Suspension revokes sessions and preserves case ownership and history so staff can reassign open work through Verification. Administrators cannot suspend themselves or remove the last active administrator. The existing fixed role enum supplies the operational roles. Changing an officer's role or jurisdiction requires moving open cases first.

The existing jurisdiction directory stores state and district codes. Districts belong to a state code and name, and codes and names are unique within the state. A primary district and effective date are stored on the officer profile. The officer records also store department, designation, mobile, availability and a supervisor. Field verification officers report to district-matched field coordinators, field staff can report to district officers, and district officers can report to state-matched sanction officers. The service validates active supervisors and rejects cycles and incompatible relationships. Move direct reports before suspending their supervisor or changing the supervisor's role or jurisdiction.

An assigned officer must have an active account, a matching role and an available, effective profile. For profiles maintained through the administration workspace, case jurisdiction is checked against the registered location of the beneficiary. District stages use the case district and state-level sanction and finance stages use the state. Legacy profiles retain their existing case-routing compatibility until their profile is maintained through the workspace. Audit events capture onboarding, activation, suspension, reactivation, profile, role, primary jurisdiction, supervisor, availability and manual case assignment changes with an actor, reason and correlation ID.

System configuration is deployment-managed. System Settings exposes the effective compliance interval, compliance time zone and payment attempt limit. The existing scheduler continues to use `sgdts.compliance.interval-ms`. The dashboard counts an active officer as overloaded when their open verification tasks reach `SGDTS_ADMIN_OVERLOAD_THRESHOLD` (default 20) and reports active officers with breached task deadlines. Change these values through deployment properties and restart the service as required by the deployment.

Apply `V15__administration.sql` and `V16__administration_extensions.sql` in sequence to deployments through V14. Apply V16 to deployments already on V15. Use the consolidated schema for a new database. Check for staff IDs that differ only by whitespace or case and resolve any duplicates before applying the unique indexes. Populate the existing district directory with the codes used by the deployment before onboarding officers. The existing bootstrap configuration establishes the first administrator.

| API under `/api/v1` | Purpose |
| --- | --- |
| `GET /admin/accounts`, `POST /admin/accounts`, `GET /admin/accounts/{id}` | Paginated directory, transactional officer onboarding and account details |
| `PUT /admin/accounts/{id}/officer`, `PATCH /admin/accounts/{id}/status`, `PATCH /admin/accounts/{id}/availability`, `GET /admin/accounts/{id}/workload` | Profile and role edits, lifecycle actions, availability and case counts |
| `GET /admin/jurisdictions/states`, `GET /admin/jurisdictions`, `POST /admin/jurisdictions`, `PATCH /admin/jurisdictions/{id}/active` | State selections, district register and district status |
| `GET /admin/officer-profiles?state=…` | Filtered, eligible case assignment candidates |
| `GET /admin/operations/metrics`, `GET /admin/operations/configuration` | Persisted operational counts and effective configuration |
| `POST /verification/tasks/{id}/reassign`, `GET /audit/{type}/{id}` | Existing workflow reassignment and resource audit history |

The standalone officer-profile write endpoints have been replaced by the account onboarding and edit APIs so profile changes share the lifecycle, validation and audit transaction. The locality catalog extends the state and district directory with sub-districts, blocks, local bodies, cities, villages and wards. Register localities under compatible parents. Additional jurisdiction assignments can overlap across different territories and support inclusive start and end dates. The history shows primary changes, superseded entries and additional assignments. For locality-specific coverage, classify the case in Verification before assigning it. Coverage extends to descendants of the assigned locality. Existing applications carry district-level data until a locality is recorded. Field coordinators retain their existing routing restrictions.

### Phase 10 file inventory

| Area | Added or updated files |
| --- | --- |
| Backend accounts and authorization | `security/AccountProvisionController.java`, `security/AccountStatus.java`, `security/AdminOperationsController.java`, `security/UserAccount.java`, `security/UserAccountRepository.java`, `config/SecurityConfig.java` |
| Backend jurisdiction and workflow | `analytics/AnalyticsJurisdiction.java`, `beneficiary/AdminJurisdictionController.java`, `beneficiary/JurisdictionDirectory.java`, `verification/OfficerAvailability.java`, `verification/OfficerProfile.java`, `verification/OfficerProfileController.java`, `verification/OfficerProfileRepository.java`, `verification/VerificationService.java`, `verification/VerificationTaskRepository.java` |
| Frontend | `pages/admin/AdminUsers.tsx`, `pages/admin/AdminDashboard.tsx`, `pages/admin/Settings.tsx`, `pages/admin/VerificationManagement.tsx`, `router/AppRouter.tsx`, `components/layout/Sidebar.tsx`, `api/officerWorkspace.ts` |
| Database | `db/migration/V15__administration.sql`, `schema-supabase.sql` |
| Tests | `OfficerWorkspaceIntegrationTest.java`, `BeneficiaryPortalBrowserTest.java`, `scripts/test-beneficiary-browser.cjs` |

The backend administrative scenario runs with `mvn -Dtest=OfficerWorkspaceIntegrationTest test`. To verify the administrator and beneficiary browser flows together, build the frontend first, set `CHROME_BINARY`, and run `mvn -Dsgdts.beneficiary.browser=true -Dtest=BeneficiaryPortalBrowserTest test`.
### Phase 10 locality, assignment and invitation extensions

Configure Spring SMTP and set `SGDTS_AUTH_RECOVERY_FROM` and `SGDTS_AUTH_RECOVERY_PAGE` to enable invitations. The setup page must be a trusted HTTPS URL serving the existing password recovery screen. Delivery runs after the account transaction commits. Account activity records queueing, delivery outcome and redemption. These events exclude tokens and password values.

| API under `/api/v1/admin` | Purpose |
| --- | --- |
| `GET/POST /jurisdictions/{district}/localities`, `PATCH /jurisdictions/localities/{id}/active` | Browse, register and change status of locality nodes |
| `GET/POST /accounts/{id}/jurisdictions`, `PATCH /accounts/{id}/jurisdictions/{assignment}/end` | Read assignment history, add coverage and record an end date |
| `GET/PUT /verification/applications/{id}/locality` | Read or set a case locality within its registered district |
| `POST /accounts/{id}/invitation` | Queue or resend a pending officer's setup invitation |

V16 adds the locality catalog and jurisdiction assignment history, a case locality reference, primary end dates and invitation setup state. Earlier primary assignments remain visible on the officer profile and in the historical audit events. The dated history register starts when an assignment is recorded through the upgraded workspace.

## Phase 11 notifications, monitoring and audit

The notification bell and inbox read persisted beneficiary, officer and account notices through a shared API. Existing application notices, clarification requests, officer assignments and reviews, compliance reminders and payment notices retain their existing producers. The browser polls every 30 seconds while the inbox or bell is active and reads the current database state after reconnecting. The legacy beneficiary list serves the most recent 100 results for dashboard and application previews. Notification responses omit phone numbers, delivery credentials, audit reasons and internal payment details.

Account activation, reactivation, suspension, role changes and jurisdiction assignment events notify the affected account. Application submissions notify active administrators who oversee the assignment backlog. Finance notifications go to active Finance Officers assigned to the application's finance review. Finance events include sanction approval when an officer is already assigned, financial validation, plan creation, stage readiness and payment success, failure and retry. Posting a batch or starting batch processing also records a notice for the finance actor. Assignment itself notifies the recipient when finance review is assigned after sanction. Supervisory alerts use the existing officer profile relationship. A suspended user can read the account notice after reactivation.

Notices generated from operational audit events are persisted in the same transaction and have a unique key composed of the audit event ID and the recipient account ID. Distinct payment attempts and administrator actions retain separate event IDs. Application submission and task assignment use existing row locks and state checks. Resubmitting an existing application or repeating an assignment to the current officer does not issue another notice. Compliance reminders keep their requirement, reminder type and effective date uniqueness rule. Overdue verification and deadline reminder jobs use task row locks to serialize concurrent transitions. Scheduler branches log failures independently so one failed branch does not suppress the other.

Operational Monitoring uses database aggregates and a paginated task list. Administrators and auditors see system-wide application, task, officer, compliance and payment activity. District visibility uses the registered district mapping. Field work follows assignment and coordinator scope. Field verifiers see their assigned verification work, sanctioning officers see assigned approvals and finance officers see assigned financial reviews and payments. Date filters refer to application submission or, for records without a submission, creation. Officer availability is a current system-wide snapshot for oversight roles.

Verification SLA uses the persisted due time and the existing 24-hour reminder window. A missed deadline opens an escalation and records the assignee, supervisor when available, timestamp and level. The assigned officer or notified supervisor can acknowledge it. Completing or cancelling the task closes the escalation. Overdue cases follow up at each level up to level 3, which is classified as critical. Configure the interval with `sgdts.escalation.follow-up-hours` (default 24 hours, zero disables follow-ups). Legacy entries retain their original task history, including any available timestamps. Operational audit records each scheduler transition and acknowledgement. A mandatory compliance flag reaching the existing CRITICAL threshold enters review and notifies assigned staff and supervisors. Verifying or waiving the underlying requirement resolves the flag through the existing compliance workflow.

Audit events use the existing append-only model. The API supports exact actor, role, action, resource type and ID, outcome and correlation ID filters alongside inclusive date bounds. New audit events cover authentication, application submission, officer workspace decisions and scheduler escalations. Use operational IDs and state labels in audit details. Treat passwords, tokens, full identity numbers and document contents as prohibited audit data. Request operations use the existing correlation context and scheduled runs establish their own IDs. Logs record the ID through MDC.

| API under `/api/v1` | Purpose |
| --- | --- |
| `GET /notification-inbox` | List the authenticated recipient's notices with pagination, event category and unread filters |
| `GET /notification-inbox/unread-count` | Count unread notices for the authenticated recipient |
| `PATCH /notification-inbox/{id}/read`, `PATCH /notification-inbox/read-all` | Mark only the authenticated recipient's notices read |
| `GET /operations`, `GET /operations/tasks` | Scoped aggregates and paginated workflow or escalation records |
| `PATCH /operations/tasks/{id}/acknowledge` | Acknowledge an open escalation as the assigned officer or notified supervisor |
| `GET /audit/events`, `GET /audit/{type}/{id}` | Paginated audit search and resource history for administrators and auditors |

Apply [V17](src/main/resources/db/migration/V17__phase11_operations.sql) after V16 on existing PostgreSQL databases. For a new database, use the consolidated Supabase schema. Production deployments using Hibernate validation need the SQL migration before starting the application. No additional email, SMS or payment provider configuration is needed for the inbox.

`/actuator/health/liveness` checks application liveness and `/actuator/health/readiness` includes database connectivity. Health details for the database-backed inbox, payment jobs, document storage metadata and most recent local scheduler runs are available to administrators and auditors through `/actuator/health/operations`. The health endpoint reports whether external storage is configured. Scheduler health reports the current instance's last run. The payment check covers persisted job data.

Run the operational workflow with `mvn -Dtest=BeneficiaryPortalIntegrationTest test`. After building the frontend and setting `CHROME_BINARY` and `PLAYWRIGHT_MODULE`, run the browser checks with `mvn -Dsgdts.beneficiary.browser=true -Dsgdts.browser=true verify`.
