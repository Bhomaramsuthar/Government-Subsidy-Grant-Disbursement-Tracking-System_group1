# Government Subsidy & Grant Disbursement Tracking System (SGDTS)

An enterprise-grade, full-stack digital government platform for administering national subsidy schemes, automating citizen eligibility scoring, orchestrating multi-stage verification workflows, and tracking Direct Benefit Transfer (DBT) grant disbursements.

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
| **Administrator** | `/admin/*` | Manage schemes, beneficiaries and claims; assign intake work; inspect eligibility and verification; manage sanction plans, stages, batches, and reports. |
| **Citizen Beneficiary** | `/beneficiary/*` | Browse schemes, complete scheme criteria, submit an application, upload supporting evidence, and track review progress. |
| **Verification Officer** | `/officer/*` | Work an officer-specific queue and history, review applicant evidence, and record **APPROVE**, **REJECT**, **RETURN_FOR_CORRECTION**, or **FLAG_FOR_REVIEW** decisions within the task SLA. |

### Verification routing

Operational work uses authenticated accounts and persistent officer profiles. Administrators create an account, register its officer type and jurisdiction profile, then assign workflow tasks. A Field Officer can coordinate a field verification assignment to an active Field Verification Officer in the same configured state/district profile; transfers require a reason and are audited. Field Verification Officers record visits, complete the scheme checklist, upload evidence, and submit versioned reports. District Officers review reports and record reasoned recommendations; their decisions do not replace the separate sanctioning authority decision. Senior and Finance stage decisions remain role-restricted. Queue identity is derived from the validated server session; supplying an officer ID in queue query parameters is rejected. Demo role switching remains a local demonstration feature and is not backend authentication.

Officer inbox notifications are persisted and polled by the interface; no websocket, SMS, or email delivery provider is configured. Officer profile jurisdiction codes are compared for officer-to-officer assignment, but beneficiary addresses currently store district/state as free text and are not resolved through an authoritative geographic registry. Configure and verify applicant jurisdiction mapping before relying on automated geographic isolation in production.

### Beneficiary evidence

Applicants can attach JPG/JPEG, PNG, PDF, TXT, DOC, and DOCX files during submission or later from the application tracker. Files are stored as PostgreSQL `bytea` records linked to the application and can be opened from the officer review dossier. Uploads are limited to 10 MB per file. Configure database backups, retention, and access controls for deployment.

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

Configure your database connection in `src/main/resources/application.properties` or set environment variables. For the one-command launcher, create a private project-root `.env` file from `.env.example` and replace its sample values with your actual Supabase credentials:

```powershell
Copy-Item .env.example .env
```

Then edit `.env` and set these values:

```dotenv
DB_URL=jdbc:postgresql://aws-0-[REGION].pooler.supabase.com:6543/postgres?sslmode=require
DB_USERNAME=postgres.[YOUR-PROJECT-REF]
DB_PASSWORD=[YOUR-PASSWORD]
```

# Start the application
.\mvnw.cmd spring-boot:run
```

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
- The frontend includes a built-in **Demo Data Mode** toggle at the top bar for testing all UI screens and workflows offline without a running database.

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

