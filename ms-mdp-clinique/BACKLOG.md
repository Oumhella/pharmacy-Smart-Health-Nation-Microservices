# Backlog

Items noted for later (`implementation-plan.md` §11, rule 6).

## Read access for other services

**Closed 2026-12-07.** Settled by G1's token contract (shared in the GC) and confirmed against the code. When a user is behind the call, G5/G2 forward that user's token and the matrix already governs it: G5 Exchange does this today (`setBearerAuth(user.accessToken())`), and `MEDECIN` / `RECEPTIONNISTE` / `PHARMACIEN` are enforced for reads and writes; dossier updates (Topic B) and dispensations (Topic C) reach us over Kafka, which carries no token. A service client is only for a call with **no user behind it** over HTTP — `client_credentials`, `sub=client_id`, no `roles`/`uid`, scopes only (the shape of the existing `ms-macert-soc` and `stats.read` branches). G1 has minted none for G5/G2 against S4 and none is requested. Messages sent to G5 and G2: forward the user token (`MEDECIN`/`RECEPTIONNISTE` for G5, `PHARMACIEN` for G2), else ask G1 for a service client + scope. **Reopen only if a group comes back needing a no-user HTTP call** — then G1 defines the scope and we add a `SCOPE_*` branch here and in `PermissionMatrix` (the comment there marks the spot).

## Patient `ins` claim

**Closed 2026-12-07.** The merged `ms-identite-ins` `AccessTokenCustomizer` emits `ins` for PATIENT accounts. G1 now creates those accounts (`/api/v1/ins/comptes/patients`, from an existing INS), so PATIENT tokens exist. **Tried with a real one 2026-12-08**: own `$everything` and file download, consent on and off, and a refusal on another dossier.

## Research consent endpoint

**Built 2026-12-08** (`conventions.md` §5): `PUT /fhir/v1/mdp/patient/{ins}/research-consent`. The toggle only stores the value: nothing goes on Topic A until the patient's next dossier change.

**Read route built 2026-12-09**: `GET` on the same path returns the stored value. Left (Person 1): `ConsentPage` must call it on load; until then it starts unchecked, even for a patient who consented.

## Deployment MinIO image

The local stack uses `cgr.dev/chainguard/minio`, pinned by digest. Signature verification is out of scope (decided 2026-12-07); the deployment image is the deployment's own choice.

## Seed data

**Closed 2026-12-07**: not a bug. The seed file writes the doctor of `cons-042` as `INPE-000001`, as `DPI_Reference.md` §5 does, and `SeedRunner` rewrites it to `INPE000000001` when loading, so a doctor token with that `inpe` can reach `pat-001` and write to `cons-042`. A database seeded before that rewrite existed keeps the old value until it is reloaded.

## CIN lookup for the pharmacy flow

**Closed 2026-12-07.** G2 resolves the CIN to an INS with G1 first, then calls S4 with the INS, which our `?patient={id}` routes already accept (`findByIdOrIns`). No CIN search, `cin` index, or duplicate-CIN handling is needed on our side. Listed in `DPI_Reference.md` §6 (point 7).

## Topic C: left to settle

The consumer is built (`conventions.md` §6). Still to agree with G2 and G1: the final topic name (an env var, `KAFKA_TOPIC_C`, default `g2.dispensation.completed`), the dead-letter topic `<topic>.dlq` and broker access for G2's producer (`DPI_Reference.md` §6, point 8). The message key does not matter to us — each dispensation is idempotent by its own `identifier` (decided 2026-12-07). The broker creates no topic by itself: someone must create the topic and its `.dlq` (same partition count).

Seen in the class repo `main` at `e8f5fee` (2026-12-09), in `ms-pharmacy-sentinel`: it reads the active prescriptions over REST, as agreed, but at `/fhir/v1/mdp/fhir/MedicationRequest` — our route has no second `fhir`, so the URL is the thing to fix on their side. It also still sends the dispensation as `POST /fhir/v1/mdp/fhir/MedicationDispense`, which we do not serve (Topic C replaced it); it has no Kafka producer yet.

Two follow-ups left by it:
- Closed 2026-12-07: the `MedicationDispense` reads (`$everything`, the search, Topic A) report the dispensed drug and expose the stored `identifier`. A dispensation that records no drug falls back to the prescription's.
- Closed 2026-12-07: the seed dispensation `disp-pres108-01` now carries `identifier` (`seed-disp-pres108-01`, a value G2 will not send), `medicament` and `atc_code`. A database seeded earlier keeps the old entry until it is reloaded.

## S3 alerts: left to settle

The abnormal-access and out-of-establishment alerts are built (`conventions.md` §3). **Real delivery checked 2026-12-08** against S3 at commit `eee5f6b` (since merged to `main`): a receptionist account logged in through `ms-identite-ins` opened three dossiers, our `macert_alerts` row turned `SENT` on the first attempt, and S3 stored the event and opened an incident. Local run with the dev profile secrets, direct calls (no gateway), the threshold lowered to 3 and shorter timers. To set outside that run: `MACERT_EVENTS_URL` and `IDENTITY_TOKEN_URI` (both default to `api-gateway`), `S4_SERVICE_CLIENT_SECRET` (nothing is sent without it), and `IDENTITY_ISSUER` equal to the issuer G1 puts in its tokens. The class code is now merged into this branch (2026-12-09): G1's updated `ms-identite-ins`, the `ms-macert-soc` client, and a shared test secret for the machine clients (`SHARED-TEST-CREDENTIALS.md` at the repo root; our client is `ms-mdp-clinique`, no scope, `aud=platform-api`). **Rerun 2026-12-09** against the real S3 and the merged `ms-identite-ins` on one local network (direct calls, no gateway, dev secrets, no dev-minted token): a real `CHU-RAB-01` receptionist read patients, and both alert types were `SENT` on the first attempt, answered `202` and held by S3 as ours (`ACCES_ANORMAL` on the day rule in one run, the night rule in another). What is left is to run the alerts against the **live gateway**, not only the local stack.

Follow-ups left by it:
- S3's `AuditEvent` read: **run 2026-12-09 by the real S3** with its own `ms-macert-soc` client (dev secret, no gateway). Its investigation read an account's accesses and parsed the date, action, dossier, establishment and IP from our Bundle, and we audited its pages under `sub=ms-macert-soc`. It found the paging bug below. Not yet run through the live gateway. We check only `sub=ms-macert-soc`, so the client's `comptes.lecture` scope does not matter.
- `ACCES_HORS_ETABLISSEMENT` — **built 2026-12-09** (`conventions.md` §3), as S3 asked. Checked on a local stack up to the queued `macert_alerts` row, then **sent to the real S3 on 2026-12-09** (`SENT`, `202`, held by S3 and grouped with the `ACCES_ANORMAL` of the same account). Decided 2026-12-09: queued about 20 min after the first such read; `MOYEN`, `GRAVE` from 5 patients; a consultation without an establishment is ignored; `GET /Encounter/{id}` by reception stays out of the read log, so consultations requested directly by id are not seen.
- **Establishment codes — resolved 2026-12-09.** One code across the platform: G3's `ms-entrepot-omop/data/etablissements.csv` (`{TYPE}-{VILLE}-{NUM}`, 9 hospitals in Fès, Rabat and Tanger). G1 emits it in `etablissement_actif`, validated against `identity.etablissements.codes` (verified in the class repo `main` at `e8f5fee`; the underscore form is retired). G5 confirmed on 2026-12-09 that it sends G1's value as `Organization/{code}`, without conversion. On our side `organizations.json` holds the 9 codes and the demo is re-based on `CHU-RAB-01`; `agent.etablissement` is still the token's value passed through verbatim. A real staff token carrying `CHU-RAB-01` ran against us on 2026-12-09 (login with CIN and one-time code on the merged `ms-identite-ins`, dossier reads, alert). Still open: pharmacies are not in G3's CSV (`PHARM-RAB-012` is our own demo value); a dev database seeded before this change keeps the old codes, because the seeder only inserts what is missing.
- The count includes every human role (a busy reception desk opening 50 dossiers in an hour raises an alert). Decided 2026-12-07: intended — no role is excluded.
- Closed 2026-12-07: the `next` link of our `AuditEvent` search is an absolute URL (`conventions.md` §5). To check at deployment: if S3 calls through the gateway, its address must match the gateway's `GATEWAY_TRUSTED_PROXIES`, or the gateway sends no `X-Forwarded-Host` and the link names our internal address. The value in `api-gateway/.env.example` covers `192.168.1.x`.
- **S3's investigation failed past 100 accesses — found 2026-12-09, worked around on our side (commit `2782b08`).** S3's `ClientHttpAuditS4` gives our `next` link to `RestClient.uri(String)`, a URI template, which encodes each `%` again: `%3A` reached us as `%253A`, we answered `400` and S3 showed a `502` with no result. The colons of a time now stay unencoded in the link (`conventions.md` §5). A `+` offset (`%2B`) would still break, but S3 sends UTC `Z`. Keep the workaround until S3 has fixed theirs. **To ask S3:** use `uri(URI)` instead of `uri(String)` in `ClientHttpAuditS4`; check that the gateway's 5 s response timeout (`MACERT_RESPONSE_TIMEOUT_MS`) suits an investigation of up to 10 pages; set `MACERT_SCOPE_COMPTES=comptes.lecture`, because G1 answers `400` to `comptes.gestion` for their client (token request checked, account lookups not run).

## Topic B: left to settle

The consumer is built (`conventions.md` §6) against a payload shape of our own: `{source, patient, consultations[{version, consultation}]}` in the field names of `DPI_Reference.md` §2. Still to agree with G5 and G1: the real payload (`DPI_Reference.md` §6, point 3), the final topic name, the message key (the INS or the consultation id would keep one patient's messages in order, which the version check assumes), the dead-letter topic `<topic>.dlq` and broker access for G5's producers. Until then the name is the setting `KAFKA_TOPIC_B` (default `g5.dossier.updated`), and the shared broker creates no topic by itself: someone must create the topic and its `.dlq` (same partition count). The reshaping is confined to `TopicBMessageReader` and `TopicBMessage`. G5 is still developing (2026-12-09): its services on the class repo `main` do not publish to Kafka yet.

Follow-ups left by it:
- **Closed 2026-12-07:** G5's copy may overwrite what S4 wrote on the same dossier (allergies, conditions, observations, attached documents, the visit report — a replaced report is not appended to `compte_rendu_history`); only insurance, consent and dispensations stay protected. We let G5 own those fields — no field-ownership logic to add.
- A narrow race: a Topic C dispensation stored between the consumer's read of a consultation and its write of `prescriptions` is lost. An optimistic check on the stored prescriptions would close it, if it matters.
- **Closed 2026-12-07:** no new patient is entered through Topic B in the project, so a dossier created there without `insurance` does not arise in practice.
- `source` is whatever the message declares: there is no token on Kafka, so the audit agent `groupe-e.<source>` is not verified.

## Topic A: left to settle

The producer is built (`conventions.md` §6). **Settled with G3 (2026-12-09):** the topic is `g4.dossier.research-consented` (setting `KAFKA_TOPIC_A`), which G3's reader listens on by default (class repo `main` at `e8f5fee`), and the message key is the INS. The shared broker creates no topic by itself.

Follow-ups left by it:
- **No outbox** — a publish that fails (broker away) is logged and dropped, then made up for by the patient's next durable change. Decided 2026-12-07: acceptable to G3; no transactional outbox needed.
- The bundle is assembled on the thread of the write. Move it to an async executor if dossiers grow large enough to slow the API.
- The Topic B consumer calls `DossierPublicationService.publishIfConsented` after each message it applies.

