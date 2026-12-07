# SGDTS deployment guide

This repository is prepared for the following deployment. No hosting service or database was created or modified as part of this work.

| Component | Location | Production target |
| --- | --- | --- |
| Frontend | `frontend/` | Vercel static Vite site |
| Backend | Repository root | Render Docker web service |
| Database | PostgreSQL | Supabase PostgreSQL |
| Uploaded documents | Backend-controlled REST calls | Private Supabase Storage bucket |

## What is already in the repository

- The backend is a Maven project using Spring Boot 3.4.5 and Java 21 (`pom.xml`). The PostgreSQL JDBC driver and Flyway PostgreSQL support are already included.
- The frontend is React 19, TypeScript, and Vite 8 (`frontend/package.json`). Its production command is `npm run build`, and Vite writes to `frontend/dist`.
- `src/main/resources/application-prod.properties` uses Flyway and Hibernate schema validation. Production does not use Hibernate schema update or create/drop.
- The database variables used by this code are `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`; the code does not use `SUPABASE_DB_URL` or `JWT_SECRET`.
- Authentication uses random bearer sessions stored in PostgreSQL, with only the token hash persisted. Passwords are BCrypt encoded. There is no JWT signing key to configure.
- Supabase Storage is called by the backend through `ConfiguredDocumentContentStorage`. `DocumentAccessService` and application ownership checks run before document reads. The application does not return public document URLs.
- The production profile now requires Supabase Storage configuration; development retains the existing database-backed fallback.
- Health endpoints are `/actuator/health/liveness` and `/actuator/health/readiness`. Readiness includes the database health check and is the Render probe path.
- CORS reads `SGDTS_CORS_ALLOWED_ORIGINS`, accepts explicit origins only, and does not allow credentials or wildcard origins.
- `schema-supabase.sql` is the consolidated schema initializer. The optional fictional test records are in `schema-supabase-demo-seed.sql` and must not be run in production.

## Deployment blockers found and addressed

1. Two migration files used Flyway version `V20`. The Aadhaar fingerprint migration is now `V21`, after the existing account display-name `V20` migration.
2. The repository ignored and did not track the Maven Wrapper JAR. The production Docker build now uses an official Maven 3.9.11 / Eclipse Temurin Java 21 build image and does not depend on the wrapper JAR.
3. The server did not bind to Render's assigned port. The production profile now uses `PORT` with a local fallback of `8080`.
4. The consolidated schema script included demo beneficiaries. Those inserts were moved to a separate, explicitly demo-only script.
5. The document-storage implementation could silently use PostgreSQL when Storage was unconfigured. Production now fails startup unless Storage is configured.
6. Vercel did not have a history-fallback rule for nested React Router paths. `frontend/vercel.json` now rewrites frontend routes to `index.html`.

## Prerequisites

- A GitHub connection to this repository for Render and Vercel.
- A Supabase project and its database password. Use a separate non-production Supabase project for initial verification.
- A Supabase Storage bucket configured as **private**.
- A Vercel frontend origin (the stable `*.vercel.app` domain or a custom domain) for the backend CORS allowlist.
- A generated, stable `SGDTS_AADHAAR_HMAC_KEY` of at least 32 characters. Back it up securely; changing it prevents duplicate detection from matching older fingerprints.
- A generated administrator setup key of at least 32 characters if using the first-administrator setup flow.

## Supabase database setup

### Choose a connection method

For a persistent Render container, use the direct connection when the Render service can reach Supabase over IPv6 or the Supabase project has IPv4 connectivity enabled. If Render has IPv4-only egress, use Supabase's shared **session** pooler and copy its exact host and username from the Supabase **Connect** dialog. The session pooler uses port 5432; the shared transaction pooler uses port 6543 and is intended for short-lived/serverless connections. This application is a persistent Spring service. Supabase documents the connection modes, IP requirements, usernames, and `sslmode=require` format in [Connect to your database](https://supabase.com/docs/guides/database/connecting-to-postgres).

The app expects a JDBC URL, for example:

```text
jdbc:postgresql://<host-from-supabase-connect>:5432/postgres?sslmode=require
```

Use the matching username from Supabase Connect (direct: commonly `postgres`; shared pooler: commonly `postgres.<project-ref>`), and supply the database password through `DB_PASSWORD`, not inside the URL. Copy the actual host and username from the dashboard rather than constructing the pooler hostname. The configured Hikari pool defaults to five connections per service instance. Keep the Render instance count multiplied by this pool size within the Supabase connection limit. Prepared statements are disabled in the JDBC pool configuration for transaction-pooler compatibility.

### Initialize a new, empty project

The current migrations start at V3 because the earlier schema is represented by the consolidated SQL file. A clean project must be initialized from that schema before Flyway can apply later migrations:

1. Create a new, empty Supabase project. Do not use this initialization procedure on a populated production project.
2. In Supabase **SQL Editor**, run `src/main/resources/schema-supabase.sql` once. It creates the application schema without demo beneficiary records.
3. For the first backend startup only, set these Render variables so Flyway records the pre-existing consolidated schema as version 20 and applies the V21 migration:

   - `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true`
   - `SPRING_FLYWAY_BASELINE_VERSION=20`

4. Check startup logs and the `flyway_schema_history` table. Confirm the baseline row at version 20 and the successful V21 migration.
5. Set `SPRING_FLYWAY_BASELINE_ON_MIGRATE=false` afterward. Future migrations will run against the established history.

For an existing database that already has valid Flyway history, leave baseline-on-migrate disabled; Flyway will apply the new V21 migration. If a populated database has no migration history, take a backup and verify its schema before baselining. Do not run the consolidated initializer or the demo seed script against an existing production database.

`schema-supabase-demo-seed.sql` contains fictional sample schemes and beneficiary rows for development demonstrations only. Apply it only after the schema initializer and only in a non-production database.

## Private document storage

1. In Supabase **Storage**, create a bucket named `sgdts-private-documents` (or choose another bucket name and set `SUPABASE_DOCUMENT_BUCKET`). Make sure **Public bucket** is off.
2. Set its maximum object size to **10 MB**. The backend accepts PDF, JPG/JPEG, PNG, TXT, DOC, and DOCX. Configure the bucket's MIME allowlist to match: `application/pdf`, `image/jpeg`, `image/png`, `text/plain`, `application/msword`, and `application/vnd.openxmlformats-officedocument.wordprocessingml.document`.
3. Set `SUPABASE_URL` to the project origin, such as `https://<project-ref>.supabase.co`, and set `SUPABASE_STORAGE_SERVICE_KEY` to the project's service-role key in Render only. This variable name is the one the current backend actually reads; it represents the Supabase service-role credential.
4. Keep `SGDTS_DOCUMENT_STORAGE_REQUIRED=true`. With production settings, a missing URL/key prevents startup. The service-role key bypasses Storage RLS, so the frontend must never receive it and the backend's document and application access checks must remain in place.
5. After deployment, verify an authorized upload/download and an unauthorized download rejection. The current health indicator reports whether Storage is configured but does not contact the bucket, so readiness alone does not prove Storage credentials are valid.

Supabase describes private-bucket behavior and access control in [Storage buckets](https://supabase.com/docs/guides/storage/buckets/fundamentals) and explains bucket-level file restrictions in [Creating buckets](https://supabase.com/docs/guides/storage/buckets/creating-buckets).

## Render backend setup

The root `render.yaml` defines a Docker web service on the `main` branch. It uses the existing root Dockerfile and requests a deploy on each commit after the service is linked. Render's Blueprint reference documents the Docker-specific `runtime`, `rootDir`, `dockerfilePath`, `dockerContext`, and `healthCheckPath` fields: [Blueprint specification](https://render.com/docs/blueprint-spec).

In Render, create a Blueprint from this GitHub repository and review the service settings before the first deploy:

| Setting | Value |
| --- | --- |
| Root Directory | `.` (repository root) |
| Runtime | Docker |
| Dockerfile Path | `./Dockerfile` |
| Docker Context | `.` |
| Build command | Defined in Dockerfile: `mvn -B -ntp -DskipTests package` |
| Start command | Dockerfile entrypoint: `java -jar /app/sgdts.jar` |
| Health-check path | `/actuator/health/readiness` |
| Port | Render supplies `PORT`; Spring Boot binds to it (fallback `8080` locally) |

Set these values in the Render service. The secret values must be entered in Render's environment settings and must not be committed:

| Variable | Required | Secret? | Notes |
| --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | Yes | No | Set to `prod`. |
| `PORT` | Platform supplied | No | Render supplies the assigned port. Do not hard-code it in the image. |
| `DB_URL` | Yes | No | JDBC URL using the Supabase Connect host and `sslmode=require`. |
| `DB_USERNAME` | Yes | No | Username matching the selected direct or pooler connection. |
| `DB_PASSWORD` | Yes | Yes | Supabase database password. |
| `DB_POOL_SIZE` | No | No | Defaults to `5` per Render instance. |
| `SGDTS_AADHAAR_HMAC_KEY` | Yes | Yes | Stable random secret, at least 32 characters. |
| `SGDTS_CORS_ALLOWED_ORIGINS` | Yes for browser access | No | Comma-separated exact frontend origins; no `*` and no trailing slash. |
| `SUPABASE_URL` | Yes | No | Supabase project origin, HTTPS only. |
| `SUPABASE_STORAGE_SERVICE_KEY` | Yes | Yes | Backend-only Supabase service-role key. Never add to Vercel. |
| `SUPABASE_DOCUMENT_BUCKET` | No | No | Defaults to `sgdts-private-documents`. |
| `SGDTS_DOCUMENT_STORAGE_REQUIRED` | No | No | Defaults to `true` in production. Keep it true. |
| `SPRING_FLYWAY_BASELINE_ON_MIGRATE` | Only for the clean-schema first startup described above | No | Set to true only for that initial baseline, then false. Existing Flyway databases should keep it false. |
| `SPRING_FLYWAY_BASELINE_VERSION` | Only for that baseline | No | Set to `20` for the consolidated schema. |
| `SGDTS_BOOTSTRAP_ADMIN_EMAIL` | Optional, first admin only | No | Set temporarily for the initial administrator setup endpoint. |
| `SGDTS_BOOTSTRAP_SETUP_KEY` | Optional, first admin only | Yes | Generate at least 32 characters; remove after creating the administrator. |

`SPRING_FLYWAY_ENABLED=true` and `spring.jpa.hibernate.ddl-auto=validate` are already set by `application-prod.properties`; do not override them with the development example values. `JWT_SECRET` is not used by this application. `SUPABASE_SERVICE_ROLE_KEY`, `SUPABASE_DB_URL`, and `CORS_ALLOWED_ORIGINS` are also not the environment variable names consumed by the current source.

### First administrator

To use the one-time setup endpoint, temporarily set `SGDTS_BOOTSTRAP_ADMIN_EMAIL` and `SGDTS_BOOTSTRAP_SETUP_KEY`, deploy, and POST the chosen administrator password and setup key to `/api/v1/auth/administrator-setup`. The password must be at least 12 characters. Remove both bootstrap values after successful account creation and redeploy. The app also has a bootstrap-password environment option, but the setup-key flow avoids keeping the administrator password in hosting configuration.

Render health checks accept 2xx or 3xx responses. The chosen readiness route checks the database and Spring readiness state. Render documents the probe behavior at [Health checks](https://render.com/docs/health-checks). The Docker build uses Maven and Java 21, matching the compiler release in `pom.xml`.

## Vercel frontend setup

Connect the same repository to Vercel and set:

| Setting | Value |
| --- | --- |
| Root Directory | `frontend` |
| Framework Preset | Vite (auto-detected) |
| Node.js Version | 22.x (Vite 8 requires Node.js `^20.19.0` or `>=22.12.0`) |
| Install command | `npm ci` |
| Build command | `npm run build` |
| Output directory | `dist` |
| Configuration | `frontend/vercel.json` |

Set this public build-time variable for Production (and for Preview only if the preview is allowed by backend CORS):

| Variable | Value |
| --- | --- |
| `VITE_API_BASE_URL` | The Render service origin, for example `https://<render-service>.onrender.com`; do not append `/api`. |

The existing API client prefixes requests with `/api/...`. The Vercel fallback serves `index.html` for nested React Router paths so refreshing `/login` or a dashboard route continues to load the SPA. Vercel documents this SPA rewrite in its [static configuration reference](https://vercel.com/docs/project-configuration/vercel-json).

Never set `SUPABASE_STORAGE_SERVICE_KEY`, `DB_PASSWORD`, `SGDTS_AADHAAR_HMAC_KEY`, the administrator setup key, or any backend secret as a `VITE_` variable. Vite variables are included in browser assets.

## CORS and deployment order

1. Create the Supabase schema and private bucket.
2. Configure and deploy the Render backend. On a clean schema, use the one-time Flyway baseline settings.
3. Deploy the Vercel frontend and copy its stable production origin.
4. Set `SGDTS_CORS_ALLOWED_ORIGINS` in Render to the exact Vercel origin (and any production custom origin), separated by commas. Do not use a wildcard.
5. Redeploy the backend after changing CORS.
6. Set `VITE_API_BASE_URL` in Vercel to the Render origin and redeploy the frontend.

Vercel preview domains are not automatically allowed by the current exact-origin policy. Add a specific preview origin only when you intend to test that preview; do not solve this with a wildcard.

## First deployment verification

- Confirm Render logs show the `prod` profile, a successful PostgreSQL connection, Flyway completion, and successful application startup. Never paste passwords or setup keys into logs or issue reports.
- Request `https://<render-service>.onrender.com/actuator/health/liveness` and `/actuator/health/readiness`. Both should return HTTP 200 when the service is up and the database is ready.
- Confirm the frontend URL and refresh a nested route such as `/login` or `/officer/dashboard`.
- Confirm the browser's API requests use the Render host and receive successful CORS preflight responses.
- Create the first administrator through the one-time setup flow, remove its bootstrap variables, then verify sign-in.
- Verify beneficiary registration, one officer workflow action, and private document upload/download with authorized and unauthorized accounts.
- Verify logs and browser assets contain no database password, service-role key, Aadhaar number, bearer token, or document contents.

No live Supabase connectivity, bucket access, Render startup, or Vercel route-refresh test can be claimed until real deployment credentials and service URLs are configured.

## Troubleshooting

| Symptom | Check |
| --- | --- |
| Render cannot detect the web service port | Confirm the app uses Render's `PORT` environment variable and that the container binds to it. |
| PostgreSQL rejects the connection | Copy the host and username from Supabase Connect, use `sslmode=require`, confirm the database password, and select a connection mode reachable from Render. |
| Pooler authentication fails | The shared pooler username includes the project reference; the direct username is usually `postgres`. Copy the exact values from Connect. |
| Flyway says the schema is non-empty or history is missing | For a new database only, run the consolidated schema once and use baseline version 20. Do not baseline an unknown populated database without backup and schema review. |
| Flyway validation fails | Check that migration history is intact and V21 is recorded after the V20 account display-name migration. Do not delete `flyway_schema_history` to bypass validation. |
| Backend fails with Storage configuration error | Set `SUPABASE_URL` and `SUPABASE_STORAGE_SERVICE_KEY`; verify the private bucket exists and `SUPABASE_DOCUMENT_BUCKET` matches it. |
| Document upload returns a Storage error | Check bucket restrictions, 10 MB limits, exact MIME type, service-role key, and Render outbound connectivity. |
| Browser reports CORS failure | `SGDTS_CORS_ALLOWED_ORIGINS` must exactly match the frontend origin including scheme and host, without a path or trailing slash. |
| Vercel refresh returns 404 | Verify Root Directory is `frontend` and the `frontend/vercel.json` rewrite is included in the deployment. |
| Vercel frontend cannot reach backend | Set `VITE_API_BASE_URL` to the Render origin only, then redeploy Vercel. |

## Updating after a GitHub push

`render.yaml` sets `autoDeployTrigger: commit` on `main`, so Render deploys a new commit when the Blueprint service is linked to this repository and branch. Vercel's Git integration creates a new deployment for a push to the connected branch. For either service, inspect the build/deploy logs and repeat the health, login, CORS, and relevant workflow checks after deployment. Render documents the current auto-deploy options in its [Blueprint specification](https://render.com/docs/blueprint-spec).

## Security notes

- Keep Render secrets in its environment settings and rotate any credential that was ever committed or shared.
- Keep the Storage bucket private and the service-role key on the backend only. The backend must remain responsible for both authorization and Storage requests.
- Keep the Aadhaar HMAC key stable and private. The application stores only an HMAC fingerprint, not a raw Aadhaar number.
- Keep CORS limited to exact, trusted production origins.
- Keep production `ddl-auto=validate`, Flyway enabled, and error stack traces disabled.
- Do not run demo seed data in production, and do not point the first deployment at a personal or already-populated database.
