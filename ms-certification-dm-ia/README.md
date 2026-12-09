# ms-certification-dm-ia — S2 · Certification & Registre DM-IA

| Information | Valeur |
| :--- | :--- |
| Service Name / Eureka | `ms-certification-dm-ia` |
| Groupe | G4 — Gouvernance IA, Cybersécurité & DPI |
| Rôle fonctionnel | Instruction des dossiers DM-IA, évaluation sur jeux de test scellés, décisions du comité, registre public des IA certifiées, re-certification et suspension. |
| IP Proxmox | `192.168.1.14` |
| Port | `8010` (local Docker Compose : `8082`) |
| Route API Gateway | `/api/v1/certification/**` |
| OpenAPI / Swagger UI | `/docs` · `/v3/api-docs` |
| Stack | Java 21, Spring Boot 3.5.16, Spring Cloud 2025.0.3, PostgreSQL 16 (Flyway), MinIO |

S2 is the "driving license test" for medical AIs: a researcher opens a dossier for an AI registered in S1, the Agency
evaluates it on sealed test sets, the certification committee decides, and certified AIs appear in a public registry.
Certification is renewed every 24 months and can be suspended after a serious incident reported by S3.

---

## 1. Quick start (local development)

From `ms-certification-dm-ia/`:

```bash
docker compose up --build
```

This starts:
- **`certification-dm-ia-postgres`** (PostgreSQL 16 on `localhost:5433`, db `certification_dm_ia`, user `certification_dm_ia_app`)
- **`certification-dm-ia-minio`** (MinIO API on `localhost:9000`, console on `http://localhost:9001`, credentials `minio` / `change-me-too`)
- **`ai-grc-stub`** (WireMock on `http://localhost:8081`): S1 (`s1.json`), S3 `decisions-s2` (`s3.json`), G1 token endpoint (`token.json`) and a demo prediction endpoint (`predictor.json`)
- **`certification-dm-ia-service`** (Spring Boot on `http://localhost:8082`, `SPRING_PROFILES_ACTIVE=dev`)

```bash
curl http://localhost:8082/actuator/health/readiness
```

### Tests (no Docker needed)

```bash
mvn verify
```

Runs **50 tests**: unit tests and end-to-end tests (`*IT`) on a **real PostgreSQL 16** (embedded binaries,
`io.zonky.test:embedded-postgres`) migrated by Flyway, with WireMock standing in for ms-identite-ins (JWKS + token
endpoint), S1, S3 and the researcher's AI, and real RS256 tokens validated by the real security chain. MinIO is replaced
by an in-memory store in these tests (`InMemoryStorageService`).

### Docker image

The image is built with `-Dmaven.test.skip=true`, which also switches off the `tests` Maven profile: test-only
dependencies (embedded PostgreSQL binaries, WireMock, ...) are never downloaded into the build, and the Maven cache is
kept between builds (`--mount=type=cache`). The host port of PostgreSQL is `5433`, so a local PostgreSQL on `5432`
does not block the stack.

---

## 2. Environment variables

| Variable | Description | Default / dev value |
| :--- | :--- | :--- |
| `SERVER_PORT` | HTTP port | `8010` |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | PostgreSQL | — |
| `MINIO_ENDPOINT`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY` | Object storage | — |
| `JWKS_URI` | JWKS of ms-identite-ins | `http://localhost:8001/oauth2/jwks` in the platform |
| `JWT_ISSUER` | Expected `iss` (empty = not checked) | _(empty)_ → `http://localhost:8001` in the platform |
| `JWT_AUDIENCE` | Expected `aud` | `platform-api` |
| `S1_BASE_URL` | S1 ms-ai-grc (M1) | — |
| `S3_BASE_URL` | S3 ms-macert-soc (decisions-s2). Empty = decisions stay queued | _(empty)_ |
| `IDENTITY_TOKEN_URI` | G1 token endpoint for S2's service token | `http://localhost:8001/oauth2/token` |
| `S2_CLIENT_ID` / `S2_CLIENT_SECRET` | S2's client_credentials client (created by G1). **Secret never in Git** | `ms-certification-dm-ia` / — |
| `M2_ALLOWED_CALLERS` | `sub` of the service tokens allowed to send M2 | `ms-macert-soc` |
| `S2_ENCRYPTION_KEY` | Base64 AES-256 key for researchers' prediction API keys (option B) | _(empty: API keys refused)_ |
| `PREDICTION_ALLOWED_HOSTS` | Demo allow-list: hosts allowed over http / private addresses (option B) | _(empty)_ |
| `EVAL_THRESHOLDS_FILE` | Thresholds per risk class | `classpath:thresholds.yml` |
| `EVAL_SAMPLE_SIZE` | Records sampled per automated run | `1000` |
| `RECERT_CRON` / `COMPLEMENT_EXPIRY_CRON` | Jobs (UTC) | `0 0 2 * * *` / `0 0 * * * *` |
| `OUTBOX_DISPATCH_DELAY_MS` | Delay between deliveries to S3 | `30000` |
| `SCHEDULING_ENABLED` | Background jobs on/off | `true` |
| `EUREKA_ENABLED`, `EUREKA_URL` | Service registry | `true`, `http://localhost:8761/eureka/` |
| `MAX_UPLOAD_MB` | Max upload size | `50` |
| `COMPLEMENT_DEADLINE_DAYS` / `COMPLEMENT_MAX_ROUNDS` | Complement loop | `15` / `3` |

### Dev-profile helpers (`SPRING_PROFILES_ACTIVE=dev` only — never on Proxmox)
- `GET /dev/jwks.json` — dev RSA public key (regenerated on every restart).
- `GET /dev/token?uid=u-1042&roles=CHERCHEUR` — user token (`CHERCHEUR`, `AGENT_AGENCE`, `MEMBRE_COMITE_CERT`).
- `GET /dev/service-token?sub=ms-macert-soc` — S3's service token (to send M2).
- `GET /dev/service-token?sub=ms-entrepot-omop&scope=stats.read` — Health Data Hub token (for `/stats`).
- `GET /dev/s1-check/{aiId}` — forwards `Authorization: Bearer ...` to S1 (M1).

### WireMock S1 fixtures (`wiremock/mappings/s1.json`)

| `aiId` | `status` | `riskClass` | `ownerUid` | Use case |
| :--- | :--- | :--- | :--- | :--- |
| `ai-7f3a21` | `REGISTERED` | `HIGH` | `u-1042` | Happy path (requires `TECHNICAL_DOC`, `INTERNAL_TEST_RESULTS`, `SECURITY_AUDIT`) |
| `ai-low01` | `REGISTERED` | `LOW` | `u-1042` | Low-risk happy path |
| `ai-other01` | `REGISTERED` | `MEDIUM` | `u-2000` | Ownership check (`403`) |
| `ai-draft01` | `SUBMITTED` | `null` | `u-1042` | Gate check (`422 AI_NOT_REGISTERED`) |
| `ai-down` | `503` | — | — | Retry + `503 S1_UNAVAILABLE` |
| `ai-slow` | `200` (5 s delay) | `LOW` | `u-1042` | Timeout + `503 S1_UNAVAILABLE` |

Option B demo endpoint: `http://ai-grc-stub:8080/predict/always-positive` (allowed by `PREDICTION_ALLOWED_HOSTS=ai-grc-stub`).

---

## 3. API

All paths are under `/api/v1/certification`. Errors use one envelope:
`{ timestamp, status, error, code, message, path, correlationId }`. `X-Correlation-Id` is accepted, generated if
missing, returned and forwarded to S1 and S3.

| Method | Path | Access | Notes |
| :--- | :--- | :--- | :--- |
| GET | `/public/registry` | public | `q`, `status`, `riskClass`, `page`, `size` |
| GET | `/public/registry/{aiId}` | public | minimal fields + `certificateNumber` |
| POST | `/dossiers` | `CHERCHEUR` (owner of the AI in S1) | M1 gate `REGISTERED` |
| GET | `/dossiers/mine` | `CHERCHEUR` | used by G3's researcher dashboard |
| GET | `/dossiers` | agent, committee | queue, `status`, `riskClass`, `assignedTo` |
| GET | `/dossiers/{id}` | owner, agent, committee | documents, complements, timeline, **decisions** |
| POST/GET/DELETE | `/dossiers/{id}/documents…` | owner (write), staff (read) | PDF, DOCX, CSV, ZIP, JSON ≤ 50 MB |
| POST | `/dossiers/{id}/submit`, `/withdraw` | owner | |
| POST | `/dossiers/{id}/claim`, `/complements`, `/accept` | `AGENT_AGENCE` | claim re-reads S1 |
| GET/POST | `/test-sets`, `/test-sets/{id}/retire` | `AGENT_AGENCE` | metadata only, never the content |
| PUT | `/dossiers/{id}/prediction-endpoint` | owner | option B; `{url, apiKey?}`, key stored encrypted |
| POST | `/dossiers/{id}/evaluations` | `AGENT_AGENCE` | `{mode, testSetId}` → `201` MANUAL / `202` AUTOMATED |
| GET | `/dossiers/{id}/evaluations` | agent, committee | |
| GET | `/evaluations/{id}` | agent, committee | results + threshold indicators |
| PUT | `/evaluations/{id}/results` | `AGENT_AGENCE` | option A: metrics, bias, robustness, notes |
| POST | `/evaluations/{id}/finalize` | `AGENT_AGENCE` | freezes, builds the report, dossier → `EVALUATED` |
| POST | `/evaluations/{id}/retry` | `AGENT_AGENCE` | option B after `FAILED` → `202` |
| GET | `/evaluations/{id}/report` | agent, committee | `404` until finalized |
| POST | `/dossiers/{id}/decision` | `MEMBRE_COMITE_CERT` | `CERTIFIED` / `REJECTED` + justification |
| GET | `/dossiers/{id}/decisions` | owner, agent, committee | versioned history |
| POST | `/registry/{aiId}/recertification` | agent, committee | `202`; also the way out of a suspension |
| GET | `/suspension-cases`, `/suspension-cases/{id}` | `MEMBRE_COMITE_CERT` | incident + S3 delivery state |
| POST | `/suspension-cases/{id}/resolution` | `MEMBRE_COMITE_CERT` | `CONFIRMED` / `MAINTAINED` + justification |
| POST | `/suspension-cases/{id}/s3-deliveries/retry` | agent, committee | relaunch deliveries in `ECHEC` |
| GET | `/indicators` | agent, committee | processing time, counts, suspensions, deliveries |
| POST | `/incidents` | **service** `sub = ms-macert-soc` | **M2** (S3 contract v2.3) |
| GET | `/stats` | **service scope** `stats.read` | Health Data Hub supervision |
| GET | `/actuator/health`, `/actuator/prometheus`, `/docs` | public / internal | |

Runnable collections: [`http/s2-handover.http`](http/s2-handover.http) (Person 1 flow),
[`http/s2-evaluation-decision.http`](http/s2-evaluation-decision.http) (Person 2 flow: evaluation, decision,
registry, M2, suspension, stats), and [`http/s2-handover.postman_collection.json`](http/s2-handover.postman_collection.json)
(Postman v2.1 collection covering the full end-to-end flow).

---

## 4. Integrations

| With | What | Direction | How |
| :--- | :--- | :--- | :--- |
| **G1 ms-identite-ins** | Token validation | S2 validates | JWKS, `iss`, `aud=platform-api`; user tokens (`uid`, `roles`) and service tokens (`sub`, `scope`) |
| **G1 ms-identite-ins** | S2's own service token | S2 → G1 | `client_credentials`, client `ms-certification-dm-ia`, cached and renewed |
| **G1 api-gateway / service-registry** | Routing | → S2 | `lb://ms-certification-dm-ia` (Eureka) |
| **S1 ms-ai-grc** | M1: read the AI (status, owner, risk class) | S2 → S1 | `GET /api/v1/ai-grc/ai-systems/{aiId}` with the user's token; 3 s, 1 retry |
| **S3 ms-macert-soc** | M2: serious incident on a certified AI | S3 → S2 | `POST /incidents`, idempotent, `202 {reference_s2}` in < 2 s |
| **S3 ms-macert-soc** | Committee decisions | S2 → S3 | `POST /api/v1/macert/incidents/{n}/decisions-s2` via a transactional outbox |
| **G3 ms-entrepot-omop** | Supervision | G3 → S2 | `GET /stats`, scope `stats.read`, source `certification` |
| **G3 researcher dashboard** | "My dossiers" + registry | G3 → S2 | `GET /dossiers/mine`, `GET /public/registry` |

### Deviations from spec S2 v1.1, and why
The S3 team implemented its contract v2.3 (`g4-ms-macert-soc-integration.md`, marked "decisions locked"); its code
already calls `decisions-s2` with a service token. S2 follows it so that the two services actually talk to each other:

| Spec v1.1 | Implemented | Reason |
| :--- | :--- | :--- |
| M2 on `POST /internal/incidents`, analyst's JWT forwarded, camelCase body, `incidentId` in the body | `POST /api/v1/certification/incidents` via the gateway, **S3's service token** (`sub = ms-macert-soc`), snake_case body, **`Idempotency-Key`** header | S3 contract §10.2 |
| `202 {suspensionCaseId, status}` / `200` on replay / `404` without certification | always `202 {"reference_s2": "DOS-CERT-AAAA-NNN"}` (replay = same reference) ; `422 AUCUNE_CERTIFICATION_ACTIVE` | S3 contract §10.2: S3 does not resend on 4xx |
| No outgoing call except S1, no service account | Decisions sent back to S3 (`EN_EXAMEN`, `SUSPENDU`, `MAINTENU`) through an **outbox** with S2's client_credentials token | S3 contract §10.5 and §13.5 |
| UUIDs only | Readable numbers: certificate `CERT-IA-AAAA-NNN`, `reference_s2` `DOS-CERT-AAAA-NNN` | S3 quotes them in its incidents |
| Roles `MEMBRE_COMITE` | Token role `MEMBRE_COMITE_CERT` mapped to internal `MEMBRE_COMITE` | real role string of ms-identite-ins |
| Port 8080 | Port 8010 | port assigned to S2 in the platform |

---

## 5. Working conventions

- **Flyway:** `V1__init.sql` (Person 1, spec appendix A), `V10__registry_m2_outbox.sql` (Person 2). Never edit a merged migration.
- **Errors:** throw `ApiException(HttpStatus, code, message)` (or `DossierStateException`); `GlobalExceptionHandler` builds the envelope.
- **Audit:** every transition or sensitive action calls `AuditService.record(...)` / `recordSystem(...)` inside the business transaction (`Propagation.MANDATORY`). `audit_event` and `decision` are append-only (database triggers).
- **Roles:** `RoleMapper` maps the G1 strings onto internal roles used in `@PreAuthorize`; `S2JwtConverter` turns service tokens into `ROLE_SERVICE` + `SCOPE_*`.
- **Object-level hiding:** a researcher reading another researcher's dossier gets `404`, not `403`.
- **Sealed test sets:** only `TestSetReader` (evaluation runner) reads them, after a SHA-256 check; no endpoint exposes content or `storageKey`.
- **Outgoing calls:** S1 only with the user's token on a request thread; S3 only from the outbox dispatcher; the researcher's endpoint only from the evaluation runner (SSRF guard re-checked before every run).

---

## 6. Status

### Person 1 (done) — spec §13.2
1.1 skeleton, Docker Compose, health, correlation, errors, OpenAPI · 1.2 Flyway V1 · 1.3 JWT security, roles, 404 hiding ·
1.4 append-only audit · 1.5 MinIO storage with SHA-256 · 1.6 S1 client + WireMock · 1.7 dossiers and state machine ·
1.8 documents · 1.9 review flow (claim, complements, accept) · 1.10 sealed test sets · 1.11 handover.

### Person 2 (done) — spec §13.3 + S3 contract v2.3 + supervision
- **2.1 Manual evaluation (option A):** create, enter results, thresholds from `thresholds.yml` (indicators only), finalize with a frozen JSON report, dossier → `EVALUATED`; one open evaluation per dossier.
- **2.2 Decision and registry:** append-only versioned decisions, registry entry with certificate number and +24-month date, public registry (search + detail, no token), decision history in the dossier.
- **2.3 Suspension (M2):** idempotent `POST /incidents` (S3 contract), suspension cases, committee resolution `CONFIRMED` / `MAINTAINED`, registry update.
- **2.4 Decisions to S3:** transactional outbox, client_credentials token, retries 1 / 5 / 15 min then hourly for 24 h, `ECHEC` + manual relaunch.
- **2.5 Jobs:** `RecertificationJob` (daily, idempotent, documents carried over, no outgoing call), `ComplementExpiryJob` (hourly), outbox dispatcher, manual re-certification (also the way out of a suspension).
- **2.6 Indicators and supervision:** `GET /indicators`, `GET /stats` (Health Data Hub envelope).
- **2.7 Automated evaluation (option B):** prediction endpoint with encrypted API key, SSRF guards (HTTPS, no private/loopback/metadata addresses, no redirects, size and time limits), random sampling, batches of 100, performance, bias per subgroup, robustness on gaussian noise, `FAILED` + retry, orphan runs failed at restart.
- **2.8 Hardening:** validation everywhere, strict M2 parsing (unknown fields refused), service-token rules, Eureka registration, `/docs`, tests that need no Docker.

### Not done / open points
1. **UI screens (spec §12)** are not part of this service: they belong to the portal shared with S1 (framework not decided). Swagger `/docs` and the `.http` collections cover the flows.
2. **Requests to G1:** create the `ms-certification-dm-ia` client (secret → `S2_CLIENT_SECRET`), open `/api/v1/certification/public/**` without token on the gateway (with rate limit), give `stats.read` to `ms-entrepot-omop`, confirm `iss` (`JWT_ISSUER`).
3. **Request to S3:** do not resend M2 on `422 AUCUNE_CERTIFICATION_ACTIVE`.
4. **Thresholds** in `thresholds.yml` are placeholders until the Agency's real rules are known (spec open point 10).
5. **Option B limits:** sealed inputs are sent to the researcher's endpoint (mitigated by random sampling and test-set rotation); the SSRF check resolves DNS before the call, a DNS-rebinding attacker could still race it — use the allow-list in production.
6. **One instance** runs the jobs; add ShedLock if the service is ever scaled out.
