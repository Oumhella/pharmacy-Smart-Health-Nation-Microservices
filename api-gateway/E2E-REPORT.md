# E2E test report: service-registry + ms-identite-ins + api-gateway

Date: 2026-12-07. Branch `business-logic` at `1757cd7`. No source, migration, `application*.yml`, Dockerfile or compose file was changed. Nothing was committed. All secrets and tokens are redacted; JWT claims are shown decoded (they hold no secrets).

**Result:** every frozen contract held. **No HTTP 500** and no ERROR or exception lines in any of the three services.

Each test was confirmed passing on a clean run, except one spec expectation that contradicts the service's own documented contract (2.2b). Findings that need action:

1. **Bug (minor).** An unauthenticated `POST /oauth2/token` with `Accept: */*` gets a `302` to `/login` instead of `401 invalid_client` (F1).
2. **Docs.** `openssl rand -base64` secrets that contain `+` break the documented `curl -u client:secret` commands (F2).
3. **Operational.** After an identity restart, the gateway returns intermittent `503` for up to about 70 s (F3).
4. **Spec mismatch.** The wrong-secret response uses the OAuth2 error format, not the uniform JSON (2.2b, documented in the README).
5. **Doc gaps** (section 6).
6. **Bug (blocking, found later in a real browser, fixed).** The CIN login form was refused with `403` by the gateway in every browser (F4).

---

## 1. Environment

| | |
|---|---|
| OS | EndeavourOS (Arch), kernel Linux 7.1.6-arch1-1, x86_64 |
| Docker | 29.9.2 (classic builder), Docker Compose 5.6.1 |
| Host IP | `192.168.8.117` (replaces 192.168.1.10 / .11 / .13: all three services run on one host) |
| Images | built from the branch with `docker compose up -d --build` (Spring Boot 3.5.16, Spring Authorization Server 1.5.8) |
| Test client | Python 3 + `requests`: a scripted browser flow (cookies, CSRF, manual redirects), with OTP codes read from `docker logs` |

## 2. Steps run

1. **Read the docs:** README.md and DEPLOYMENT.md of the three folders.
2. **Created `.env`** in each folder from `.env.example`:
   - IPs → `192.168.8.117`;
   - every secret generated fresh with `openssl rand -base64 32`;
   - the other changes are listed in section 5.
3. **Keystore** (ms-identite-ins DEPLOYMENT §2): `keytool -genkeypair -keyalg RSA -keysize 3072 -storetype PKCS12 -alias identity-signing` → `ms-identite-ins/secrets/identity-signing.p12` (gitignored), `chmod 644` so the container user can read it.
4. **Removed the identity MySQL volume** left over from an earlier test session, so that the first start was a fresh database.
5. **Started the services in order**, waiting for each to be healthy and UP in Eureka:
   - `service-registry`: `docker compose up -d --build`;
   - `ms-identite-ins`: same command;
   - `api-gateway`: same command.
6. **Checked the identity startup log** (all present):
   - Flyway `Migrating schema identity_db to version "1"` … `"8 - patient accounts"`, then `Successfully applied 8 migrations … now at version v8`;
   - `Seeded OAuth2 client '…' (identity.seed-clients=true)` for platform-dev-client, platform-backoffice, dpi-ingest, ms-mdp-clinique, entrepot-omop and pharmacy-sentinel;
   - `Created SUPER_ADMIN account admin@smart-health.ma (id 1).`;
   - `DiscoveryClient_MS-IDENTITE-INS/ms-identite-ins:192.168.8.117:8001 - registration status: 204`.
   - Only warnings: Flyway "MySQL 8.4 is newer than this version of Flyway", and the LoadBalancer default-cache notice. Both are harmless.
7. **Loaded the demo seed** `seed/mysql/01-identite-ins-demo.sql` with the DEPLOYMENT command: 5 patients and the DGSN register.
8. **Ran the test script**, everything through `http://192.168.8.117:8080` (Eureka checked on `:8761`):
   - A first pass exposed three problems in the test client itself: Basic auth not URL-encoded (see F2); a correlation-ID header dict reused between calls; `uid` compared as a number although it's documented as a string.
   - After fixing the client, I reset the identity database (`docker compose down -v`, `up -d`, seed reloaded) and ran the whole suite again. That is the run reported here.
   - Tests 1.1 and 7.x of that run fell inside the Eureka propagation window right after the reset (see F3). I re-ran them once the services were stable, and they passed.
9. **Restarted identity** (`docker compose restart ms-identite-ins`) inside the suite for test 8.

## 3. Results

| # | Test | Result | Evidence |
|---|---|---|---|
| **1** | **Infra** | | |
| 1.1 | Eureka lists API-GATEWAY and MS-IDENTITE-INS, both UP | PASS | `/eureka/apps`: `API-GATEWAY: [UP], MS-IDENTITE-INS: [UP]` |
| 1.2 | Eureka dashboard shows both | PASS | `:8761/` HTML contains both names |
| 1.3 | Discovery returns the configured issuer | PASS | `/.well-known/openid-configuration` and `/.well-known/oauth-authorization-server` both give `issuer = http://192.168.8.117:8080`; `token_endpoint` is on `:8080` |
| 1.4 | `/oauth2/jwks` is public | PASS | 200 without a token; 1 RSA key, `RS256`, `kid identity-202…` |
| 1.5 | No token on `/api/v1/ins/**` | PASS | 401, uniform JSON `code=UNAUTHENTICATED`, `correlation_id` equals the sent `X-Correlation-ID` |
| 1.6 | Unrouted path | PASS | Without a token: 401, because the gateway authenticates before routing (as documented). With a token: `/foo` → 404 `RESOURCE_NOT_FOUND`, uniform JSON |
| C.1 | `X-Correlation-ID` forwarded | PASS | Echoed in the response; the same ID appears in the gateway access log and the identity log (`[cid=…]`) |
| C.2 | No `X-Correlation-ID` sent | PASS | The gateway generates one |
| **2** | **Machine clients (client_credentials)** | | |
| 2.1 | platform-backoffice | PASS | `sub=platform-backoffice`, `scope=[comptes.gestion]`, `aud=platform-api`, `iss` correct, no `roles` |
| 2.1 | entrepot-omop | PASS | `sub=entrepot-omop`, `scope=[stats.read]`, `aud=platform-api`, no `roles` |
| 2.1 | dpi-ingest | PASS | `sub=dpi-ingest`, `scope=[entrepot.ingest]`, `aud=platform-api`, no `roles` |
| 2.1 | ms-mdp-clinique | PASS | `sub=ms-mdp-clinique`, no `scope` claim, `aud=platform-api`, no `roles`. Claims: `aud exp iat iss jti nbf sub` |
| 2.2a | Wrong secret → 401 | PASS | `401 {"error":"invalid_client"}` |
| 2.2b | Wrong secret → **uniform JSON** | **FAIL (spec vs doc)** | Body is the OAuth2 format `{"error":"invalid_client"}`. ms-identite-ins README §12 says: *"OAuth2 endpoints (`/oauth2/*`) keep the standard OAuth2 error format (`error`, `error_description`)."* So the service behaves as documented; the tester spec's expectation differs. See section 4 |
| 2.3 | Client asks for a scope it doesn't have | PASS | `400 {"error":"invalid_scope"}` (ms-mdp-clinique asking for comptes.gestion) |
| **3** | **Accounts** (back-office token, scope comptes.gestion) | | |
| 3.1 | MEDECIN with an affectation | PASS | 201, roles `[MEDECIN]`, `inpe=INPE000000002`, affectation `CHU_RABAT` |
| 3.2 | PHARMACIEN | PASS | 201, roles `[PHARMACIEN]`, `inpe=INPE000000003` |
| 3.3 | RECEPTIONNISTE (CHU_RABAT) | PASS | 201, roles `[RECEPTIONNISTE]` |
| 3.4 | PATIENT from an existing INS (`POST /api/v1/ins/comptes/patients`) | PASS | 201, INS-MA-2026-77120345: name and CIN `CD789012` copied from the MPI identity, roles `[PATIENT]` |
| 3.5 | Same INS again | PASS | 409 `IDENTITE_DEJA_LIEE` |
| 3.6 | Unknown INS | PASS | 404 `IDENTITE_INTROUVABLE` |
| 3.7 | One person with several roles = one account | PASS | MEDECIN with CIN EF345678 (TAZI), then PATIENT from INS-MA-2026-66310982: same account id 6, roles `[PATIENT, MEDECIN]` |
| 3.8 | Same CIN as PHARMACIEN too | PASS | Same id 6, roles `[PATIENT, MEDECIN, PHARMACIEN]`, one `inpe` shared by both professional roles |
| 3.9 | Invalid CIN | PASS | 400 `VALIDATION_ERROR`, uniform JSON |
| **4** | **User login** (authorization_code + PKCE S256, platform-dev-client, CIN + OTP from the logs) | | |
| 4 | MEDECIN | PASS | `uid "2"`, `email`, `roles [MEDECIN]`, `inpe`, `etablissements [CHU_RABAT]`, `etablissement_actif CHU_RABAT`, `aud platform-api`, `iss` correct; refresh token issued |
| 4 | PHARMACIEN | PASS | `roles [PHARMACIEN]`, `inpe`; no `ins` |
| 4 | RECEPTIONNISTE | PASS | `roles [RECEPTIONNISTE]`, `etablissements [CHU_RABAT]`, `etablissement_actif CHU_RABAT`; no `inpe` and no `ins` |
| 4 | PATIENT | PASS | `roles [PATIENT]`, `ins INS-MA-2026-77120345`; no `inpe` |
| 4 | MEDECIN + PATIENT + PHARMACIEN | PASS | All three roles, `inpe`, `ins`, `etablissements [CHU_CASA, CHU_RABAT]`. `etablissement_actif` absent, which the README documents for "several and none chosen" |
| 4 | SUPER_ADMIN (e-mail + password) | PASS | `roles [SUPER_ADMIN]`, `uid "1"` |
| 4 | Wrong OTP | PASS | Redirected to `/login/otp?error`; no code issued |
| 4 | Redirects | PASS | Every `Location` during the login stayed on `:8080` (none to `:8001`) |
| **5** | **Patient-only token** | | |
| 5.1 | Own INS | PASS | 200 |
| 5.2 | Another patient's INS | PASS | 403, uniform JSON `FORBIDDEN` |
| 5.3 | `GET /api/v1/ins/by-cnie/**` | PASS | 403 |
| 5.4 | `POST /api/v1/ins/match` | PASS | 403 |
| 5.5 | Control: MEDECIN token on the same three calls | PASS | 200, 200, 200 |
| 5.6 | MEDECIN + PATIENT token is not "patient-only" | PASS | `/by-cnie` → 200 |
| **6** | **pharmacy-sentinel** (public client) | | |
| 6.1 | Login (PKCE, no secret) | PASS | Response has `access_token`, `refresh_token`, `id_token`, `expires_in 899`; claims `roles [PHARMACIEN]`, `inpe` |
| 6.2 | Refresh with `client_id` only | PASS | New access token **and** new refresh token, each different from the previous one |
| 6.3 | Reuse of the old refresh token | PASS | `400 invalid_grant` |
| 6.4 | `/oauth2/revoke` (token + client_id), then refresh | PASS | Revoke 200, then refresh `400 invalid_grant` |
| 6.5 | Wrong `redirect_uri` | PASS | 400, no redirect |
| 6.6 | Missing PKCE | PASS | 302 to the callback with `error=invalid_request`, `error_description` mentioning `code_challenge` |
| 6.7 | Token exchange without `code_verifier` (bogus code) | **PASS with a finding** | With `Accept: application/json` → 401; with a `code_verifier` → `400 invalid_grant`. With `Accept: */*` (the default for curl and browser `fetch`) → **302 to `/login`**. See F1 |
| 6.8 | CORS preflight on `/oauth2/token` from `http://localhost:5173` | PASS | 200; `Access-Control-Allow-Origin: http://localhost:5173`; methods include POST; `Allow-Headers: content-type` |
| 6.9 | Actual POST from that origin | PASS | One `Access-Control-Allow-Origin` value (no duplicate header) |
| 6.10 | Preflight from an unlisted origin | PASS | 403, no ACAO |
| **7** | **Refresh reflects changes** (account TAZI, three roles, dev client) | | |
| 7.1 | `DELETE /comptes/pharmaciens/6`, then refresh | PASS | 204; refreshed token roles `[PATIENT, MEDECIN]` |
| 7.2 | `DELETE /comptes/medecins/6`, then refresh | PASS | 204; roles `[PATIENT]`; `inpe` and `etablissements` gone |
| 7.3 | Remove the last role (account → `INACTIF`), then refresh | PASS | 204; refresh `400 {"error":"invalid_grant","error_description":"Compte désactivé."}` |
| 7.4 | Deactivated account requests an OTP | PASS | No code generated |
| **8** | **Restart identity** | | |
| 8.1 | Clients not seeded again | PASS | Log: `OAuth2 client '…' already registered` for all 6; no `Seeded …`; no `Created SUPER_ADMIN` |
| 8.2 | One DB row per client | PASS | `oauth2_registered_client`: 6 client_ids, count 1 each |
| 8.3 | User access token from before the restart | PASS | 200 |
| 8.4 | client_credentials token from before the restart | PASS | 200 |
| 8.5 | Refresh token from before the restart | PASS | 200 (tokens are stored in MySQL) |
| 8.6 | Signing key unchanged | PASS | Same `kid` |
| **9** | **Any 500** | PASS | No 5xx except the 503s of F3. No `ERROR` or exception line in the identity or gateway logs (service-registry: only the INFO "no Bean Validation provider" notice) |

Totals:
- **59 checks; 58 pass.** 2.2b fails against the tester spec but matches the documented contract.
- One finding sits inside a passing check: F1, found while running 6.7.

## 4. Findings (not fixed: causes and proposed fixes only)

### F1. Unauthenticated `POST /oauth2/token` redirects to the login page (ms-identite-ins, minor)

> **Update (same day): fixed** in `AuthorizationServerConfig` (uncommitted). A `401 invalid_client` entry point is registered for `/oauth2/token`, `/oauth2/revoke` and `/oauth2/introspect` ahead of the login redirect. Two tests were added to `AuthorizationServerIntegrationTest`; the full suite passes (230 tests, 0 skipped). Re-verified live through the gateway: 401 `invalid_client` for every `Accept`, CORS header present, `/oauth2/authorize` still → `/login`, and tests 4, 5, 6 and 7 re-run green.

**Request and response** (through the gateway; ms-identite-ins answers directly the same way):

```
POST /oauth2/token   Accept: */*
grant_type=authorization_code&client_id=pharmacy-sentinel&code=bogus&redirect_uri=http://localhost:5173/auth/callback
-> HTTP/1.1 302 Found
   Location: http://192.168.8.117:8080/login

Same request with Accept: application/json        -> 401 Unauthorized
Same request with code_verifier=...               -> 400 {"error":"invalid_grant"}
grant_type=refresh_token&refresh_token=x (no client_id), Accept: */*  -> 302 /login
```

**When it happens:** a token request where no client can be identified. Two common cases: a public client that forgets `code_verifier`, or forgets `client_id` on a refresh.

**Effect:** curl and browser `fetch` send `Accept: */*`. The client then gets an HTML login page (after following the 302) instead of `401 invalid_client`. In a browser, CORS also hides the redirect, so the frontend developer sees an opaque network error instead of an OAuth2 error. Valid requests are unaffected.

**Cause:** [AuthorizationServerConfig.java:65-67](../ms-identite-ins/src/main/java/com/g1/msidentiteins/security/AuthorizationServerConfig.java#L65-L67):

```java
.exceptionHandling(exceptions -> exceptions.defaultAuthenticationEntryPointFor(
        new LoginUrlAuthenticationEntryPoint("/login"),
        new MediaTypeRequestMatcher(MediaType.TEXT_HTML)))
```

`MediaTypeRequestMatcher(TEXT_HTML)` also matches `Accept: */*`. The login redirect therefore applies to the token endpoint as well, not only to the browser-facing `/oauth2/authorize`.

**Proposed fix (not applied).** Ignore `*/*` in the matcher:

```java
MediaTypeRequestMatcher html = new MediaTypeRequestMatcher(MediaType.TEXT_HTML);
html.setIgnoredMediaTypes(Set.of(MediaType.ALL));
```

Alternatively, limit the login entry point to `/oauth2/authorize`. The token endpoint then falls through to Spring Authorization Server's `401 invalid_client`. Add a test: `POST /oauth2/token` with no client and `Accept: */*` → 401.

### F2. Secrets from `openssl rand -base64` break `curl -u client:secret` (docs)

**Observed:**
- With a `platform-backoffice` secret containing `+` (generated as the spec says, `openssl rand -base64 32`): `curl -u platform-backoffice:<secret>` → `401 {"error":"invalid_client"}`.
- The same secret URL-encoded inside Basic auth → 200.
- The container had exactly the `.env` value (hashes compared).
- `client_secret_post` is not enabled for this client, so a form parameter isn't a workaround either.

**Cause:** RFC 6749 §2.3.1 says the client id and secret are form-urlencoded before Base64. Spring Authorization Server URL-decodes them, so `+` becomes a space and `%xx` is decoded. This is correct server behaviour.

The documentation is what doesn't fit:
- ms-identite-ins DEPLOYMENT §3 recommends `openssl rand -base64 24`;
- DEPLOYMENT §5 and README §8 then use `curl -u platform-backoffice:<DEV_BACKOFFICE_CLIENT_SECRET>`.

Roughly 1 secret in 2 contains `+`. The groups receiving client secrets (G3 entrepot-omop, G4 dpi-ingest / ms-mdp-clinique) will hit this with curl or a naive HTTP client.

**Proposed fix (docs only).** In DEPLOYMENT §3, generate client secrets with `openssl rand -hex 32` (URL-safe). Add one line wherever Basic auth is shown: "a secret containing `+ / = %` must be URL-encoded inside Basic auth (RFC 6749 §2.3.1)".

### F3. Gateway returns 503 for up to about 70 s after an identity restart (operational)

**Observed** after `docker compose restart ms-identite-ins`:

```
15:55:52 service-registry  Cancelled instance MS-IDENTITE-INS/ms-identite-ins:192.168.8.117:8001
15:56:01 service-registry  Registered instance MS-IDENTITE-INS/...:8001 with status UP
15:56:48 api-gateway  WARN RoundRobinLoadBalancer : No servers available for service: ms-identite-ins
15:56:48 api-gateway  WARN circuitbreaker : Circuit breaker 'ms-identite-ins' changed state: CLOSED -> OPEN
15:56:58 api-gateway  INFO circuitbreaker : ... OPEN -> HALF_OPEN
15:57:01 GET /.well-known/openid-configuration -> 200 again
```

In between, requests alternated between working (the gateway's stale entry has the same IP:port) and the uniform `503 SERVICE_UNAVAILABLE` fallback.

**Cause:** normal Eureka propagation. On shutdown the instance cancels itself. The new registration then has to pass through:
- the server's 30 s read-only response cache;
- the gateway's 30 s registry fetch;
- the LoadBalancer cache (35 s by default).

Tokens and data are not affected (test 8 passed).

**Proposed fix (config, optional).** Lower these values in production if the restart window matters:
- registry: `eureka.server.response-cache-update-interval-ms` (e.g. 5000);
- gateway: `eureka.client.registry-fetch-interval-seconds` (e.g. 5) and `spring.cloud.loadbalancer.cache.ttl` (e.g. 5s).

Otherwise, document "wait about a minute after restarting identity" in api-gateway DEPLOYMENT.

### F4. Browsers get 403 when posting the CIN login form through the gateway (api-gateway, blocking; fixed)

Found later, with headless Firefox driving space-selector-ui (login, tiles, refresh, logout). The Python client of this report never sent an `Origin` header, so it missed it.

- **Cause.** Spring Security for WebFlux adds `Referrer-Policy: no-referrer` to every gateway response, including the identity `/login` page. Under that policy browsers send `Origin: null` on form POSTs (Fetch spec, so Chrome too). `null` is not in `CORS_ALLOWED_ORIGINS`, and the gateway's CORS check answers `403` before ms-identite-ins sees the request.
- **Reproduce.** `POST /login/otp/send` with a valid session and CSRF token: `Origin: null` gives 403; without `Origin`, or with the gateway's own origin, it gives 302 to `/login/otp`.
- **Fix.** `SecurityConfig` sets `Referrer-Policy: same-origin`: same-origin POSTs carry the real origin (passes CORS), and nothing is sent to other sites. Test: `GatewayRoutingSecurityIntegrationTest.loginFormPostFromTheBrowserIsForwardedWithItsOwnOrigin`.
- **Verified.** Firefox run of space-selector-ui on `http://<LAN IP>:5174` against the rebuilt containers: 18/18 checks (login, tiles from the roles, automatic refresh and rotation, reload, forged callback refused, logout with revocation, CIN asked again).
- **Deployment note.** If a reverse proxy (TLS) sits in front of the gateway, the browser's origin (`https://…`) differs from what the gateway sees. Add that public origin to `CORS_ALLOWED_ORIGINS`, or the same 403 comes back.

### Note on 2.2b (spec vs documented contract)

The tester spec expects the uniform JSON for a wrong client secret. ms-identite-ins README §12 excludes `/oauth2/*` on purpose: OAuth2 client libraries parse `error` / `error_description` (RFC 6749 §5.2). I recommend keeping the current behaviour and updating the spec. If the uniform body is really wanted, it should be added alongside the `error` field, not instead of it.

### Note: rate limits during tests

The gateway's per-IP limits are:
- `/oauth2/token`: 1/s, burst 10;
- other `/oauth2/**`, `/login/**` and `/.well-known/**` routes: 10/s, burst 20.

They returned `429` (uniform JSON) when the script ran logins back to back, so the script now paces its calls. The limits work as designed. But in a classroom where every student is behind one NAT address, the token limit is shared by everyone. Raise `RATE_LIMIT_TOKEN_*` in the gateway `.env` if logins start failing with 429.

## 5. `.env` changes (values differing from `.env.example`)

**service-registry/.env**
- `EUREKA_INSTANCE_HOSTNAME=192.168.8.117` (IP replacement only).

**ms-identite-ins/.env** (every 192.168.1.x replaced by 192.168.8.117)

| Variable | Value |
|---|---|
| `IDENTITY_ISSUER` | `http://192.168.8.117:8080` |
| `EUREKA_URL`, `EUREKA_INSTANCE_IP_ADDRESS` | host IP |
| `JWT_KEYSTORE_PASSWORD`, `DB_PASSWORD`, `MYSQL_ROOT_PASSWORD` | generated (`openssl rand -base64 32`) |
| `SEED_CLIENTS` | `true` |
| `DEV_CLIENT_SECRET`, `DEV_BACKOFFICE_CLIENT_SECRET` | generated |
| `ENTREPOT_CLIENT_SECRET`, `DPI_INGEST_CLIENT_SECRET`, `MDP_CLINIQUE_CLIENT_SECRET` | generated |
| `DEV_CLIENT_REDIRECT_URI` | `http://192.168.8.117:5173/callback` (IP replacement) |
| `SENTINEL_REDIRECT_URIS` | `http://localhost:5173/auth/callback` |
| `SUPER_ADMIN_EMAIL` | `admin@smart-health.ma` (example value kept) |
| `SUPER_ADMIN_PASSWORD` | generated |
| `OTP_LOG_CODES` | `true` |
| `SMTP_HOST` | empty (codes are logged instead) |

**api-gateway/.env**

| Variable | Value | Why |
|---|---|---|
| `EUREKA_URL`, `EUREKA_INSTANCE_IP_ADDRESS`, `IDENTITY_ISSUER` | host IP | IP replacement |
| `IDENTITY_JWK_SET_URI` | `http://192.168.8.117:8001/oauth2/jwks` | IP replacement |
| `FRAUDE_SERVICE_URI`, `HEALTH_*_URI` | host IP | IP replacement (ms-ia-fraude not started) |
| `CORS_ALLOWED_ORIGINS` | `http://192.168.8.117:5173,http://localhost:5173` | **added `http://localhost:5173`**, needed for the Sentinel CORS test (6.8) |
| `GATEWAY_TRUSTED_PROXIES` | `'192\.168\.8\.\d{1,3}\|127\.0\.0\.1\|0:0:0:0:0:0:0:1'` | LAN prefix adapted to 192.168.8.x |
| `REDIS_PASSWORD` | generated | |

Other files created (all gitignored, except this report):
- `ms-identite-ins/secrets/identity-signing.p12`
- `api-gateway/E2E-REPORT.md` (this file, not committed)

## 6. Documentation issues

1. **Secret generation vs `curl -u`** (ms-identite-ins DEPLOYMENT §3 and §5, README §8): see F2.
2. **Seeded-client list incomplete** (ms-identite-ins DEPLOYMENT §4, "On the first start, expect in the log", item 2): it doesn't mention `Seeded OAuth2 client 'pharmacy-sentinel'`, which appears whenever `SENTINEL_REDIRECT_URIS` is set (it was in this run).
3. **Stale ms-ia-fraude comment** (api-gateway `.env.example`): it says *"ms-ia-fraude: not registered in Eureka, so its routes use a direct URL"*. Commit `1757cd7` registers ms-ia-fraude in Eureka, and the route default is `lb://ms-ia-fraude`. The comment and the `FRAUDE_SERVICE_URI` line should be updated together with how the route is meant to work now.
4. **Browser check in ms-identite-ins DEPLOYMENT §5** ("Open `http://<gateway>/login`, log in"): with no OAuth2 request in progress, a successful login redirects to `/`. Through the gateway, `/` answers `401` uniform JSON ("Authentification requise (jeton Bearer valide)"). That looks like a failure although the login worked. Suggest testing through an authorize URL instead, e.g. `…/oauth2/authorize?response_type=code&client_id=platform-dev-client&redirect_uri=…&scope=openid&code_challenge=…&code_challenge_method=S256`, or saying that the 401 on `/` is expected.
5. **Restart window** (api-gateway DEPLOYMENT): F3 is worth a sentence. "After restarting ms-identite-ins, the gateway may answer 503 for up to about a minute."
6. **Small precision for the tester spec:** an unauthenticated request to an unrouted path gives 401, not 404 (the gateway authenticates first, as its README says); 404 `RESOURCE_NOT_FOUND` comes only with a valid token.

## 7. State left on the machine

- The three stacks are running: `service-registry`, `ms-identite-ins` + `ms-identite-ins-mysql`, `api-gateway` + `api-gateway-redis`.
- The identity database holds the demo seed plus the test accounts:
  - ids 2–5: MEDECIN, PHARMACIEN, RECEPTIONNISTE, PATIENT (CD789012);
  - id 6: TAZI, now `INACTIF`.
- Stop with `docker compose down` in each folder. Add `-v` in ms-identite-ins to wipe the test data.
