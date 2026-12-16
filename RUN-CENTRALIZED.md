# Running the platform centralized on one machine (G1 + G2 + G4)

`docker-compose.central.yml` runs the whole platform — control plane + Group 1, 2
and 4 — as **one Compose project on one Docker network**, so every service finds
its neighbours by name and the browser only talks to the gateway and the
frontends. G3 and G5 are added in a later iteration.

This is separate from the old split model (`deploy-compose.control.yml` +
`deploy-compose.g*.yml`, one per machine) and from the local `docker-compose.yml`.
Those are left untouched.

---

## What runs

| Area | Services |
|---|---|
| Control plane | Eureka (`service-registry`), API gateway (+ Redis), `ms-identite-ins` (+ MySQL), Kafka (+ topic init) |
| Group 1 | `ms-facturation-amo`, `ms-ia-fraude` (+ Postgres each, + fraud Kafka worker), frontends `space-selector-ui`, `g1-portal-ui`, `admin-ui` |
| Group 2 | `ms-pharmacy-sentinel`, `ms-citizen-multilingual` (+ Postgres each), frontends `pharmacy-web`, `citizen-frontend` |
| Group 4 | `ms-ai-grc`, `ms-certification-dm-ia`, `ms-macert-soc`, `ms-mdp-clinique` (+ Mongo, 3×Postgres, 2×MinIO), frontends `mdp-portal`, `g4-governance-ui`, `macert-front` |

### Ports (on `PUBLIC_HOST`)

| Port | Opens | | Port | Opens |
|---|---|---|---|---|
| 8080 | API gateway (all API + login) | | 5173 | g1-portal-ui |
| 8761 | Eureka dashboard | | 5174 | space-selector-ui (**login entry point**) |
| 8001 | ms-identite-ins | | 5175 | g4-governance-ui |
| 8002 | ms-facturation-amo | | 5176 | macert-front |
| 8003 | ms-ia-fraude | | 5178 | admin-ui |
| 8004 | ms-pharmacy-sentinel | | 5180 | mdp-portal *(was 5174 in the split deploy)* |
| 8005 | ms-citizen-multilingual | | 5181 | pharmacy-web *(was 5173 in the split deploy)* |
| 8009–8012 | G4 backends | | 8090 | citizen-frontend |

Databases, MinIO, Mongo, Redis and Kafka are internal only (not published).

---

## Images

- **The 4 G4 backends** (`ms-ai-grc`, `ms-certification-dm-ia`, `ms-macert-soc`,
  `ms-mdp-clinique`) are **pulled from Docker Hub** — the compose has no `build:`
  for them. Build and push them once with `scripts/push-g4-images.sh`.
- **Everything else** (G1, G2, and the 3 G4 frontends) is **built on the deploy
  host** by `up -d --build`. The frontends are built here on purpose: their
  gateway/redirect URLs bake in at build time, so building on the target lets
  `PUBLIC_HOST` take effect.
- **Docker Hub repos default to _private_.** If the `g4-*` repos are private, the
  deploy host must `docker login` as the owner of `DOCKERHUB_NAMESPACE` before
  `up`/`pull`, or the pull fails with "pull access denied / not found". Either log
  in on the deploy host, or make the four repos public in Docker Hub settings.

As the other groups publish their own Docker Hub images, swap their `build:`
blocks for `image:` the same way the G4 backends are done.

---

## One-time setup

**1. Configure `.env`**

```bash
cp .env.central.example .env
# fill every CHANGE_ME: openssl rand -hex 32 for each (all different)
# copy SHARED_CLIENT_SECRET from SHARED-TEST-CREDENTIALS.md
```

Leave `PUBLIC_HOST=localhost` if you open the platform from the same machine;
set it to the machine's LAN IP to reach it from other machines (then rebuild the
frontends — see "Changing the host").

**2. Create the JWT signing keystore** (identity won't start without it)

```bash
mkdir -p ms-identite-ins/secrets
keytool -genkeypair -alias identity-signing -keyalg RSA -keysize 2048 \
  -storetype PKCS12 -keystore ms-identite-ins/secrets/identity-signing.p12 \
  -storepass "<JWT_KEYSTORE_PASSWORD from .env>" -dname "CN=identity" -validity 3650
```

(`scripts/setup-env.sh` also generates this if you prefer. The alias and password
must match `JWT_KEY_ALIAS` / `JWT_KEYSTORE_PASSWORD` in `.env`.)

**3. Push the G4 backend images** (from a machine with Docker + Docker Hub access)

```bash
docker login
./scripts/push-g4-images.sh        # reads DOCKERHUB_NAMESPACE / IMAGE_TAG from .env
```

---

## Start

```bash
docker compose -f docker-compose.central.yml up -d --build
```

Compose pulls the 4 G4 backends, builds the rest, and starts everything in
dependency order (databases/Kafka healthy → services → frontends). First build is
long. Follow a service with:

```bash
docker compose -f docker-compose.central.yml logs -f ms-identite-ins
```

Stop / reset:

```bash
docker compose -f docker-compose.central.yml down            # keep data
docker compose -f docker-compose.central.yml down -v         # also wipe volumes
```

---

## Verify

1. **Eureka** — `http://localhost:8761` lists `MS-FACTURATION-AMO`, `MS-IA-FRAUDE`,
   `MS-PHARMACY-SENTINEL`, `MS-CITIZEN-MULTILINGUAL`, `MS-AI-GRC`,
   `MS-CERTIFICATION-DM-IA`, `MS-MACERT-SOC`, `MS-MDP-CLINIQUE`, `API-GATEWAY`,
   each with its service name as the instance host.
2. **Issuer** — `curl http://localhost:8080/.well-known/openid-configuration` and
   check `"issuer"` equals `http://localhost:8080` (i.e. `http://PUBLIC_HOST:8080`).
3. **Gateway health** — `curl http://localhost:8080/actuator/health` → `UP`.
4. **Login** — open `http://localhost:5174` (space selector), log in with a seeded
   CIN. Without SMTP, the one-time code is in the identity log:
   `docker compose -f docker-compose.central.yml logs ms-identite-ins`.
5. **Spaces** — from the selector open the patient portal (`:5180`), governance
   (`:5175`), maCERT (`:5176`); pharmacy (`:5181`) and citizen (`:8090`) load.
6. **Dispensation (G2→G1/G4)** — publish a test `MedicationDispense` from pharmacy;
   confirm one FSE in facturation and the DPI update in mdp-clinique (deduped by
   event id). Needs `FACTURATION_DISPENSATION_CLIENT_ID/SECRET` set to a client G4
   authorizes with `prescriptions.read` for the full prescription lookup.

> After identity (re)starts, the gateway may answer 503 for up to ~1 min until the
> registry has its address. Wait and retry.

---

## Changing the host (`PUBLIC_HOST`)

Backends read it at runtime, but **frontends bake it in at build time**. After
changing `PUBLIC_HOST`, rebuild so the frontends and the gateway CORS agree:

```bash
docker compose -f docker-compose.central.yml up -d --build
```

The issuer, CORS origins and every OIDC redirect URI are derived from
`PUBLIC_HOST` inside the compose file, so that one change is enough.

---

## Troubleshooting

- **Login page returns 403** — the frontend origin isn't in gateway CORS. CORS is
  built from `PUBLIC_HOST`; make sure the URL in the browser uses exactly that host.
- **Browser lands on `:8001` during login** — `GATEWAY_TRUSTED_PROXIES` doesn't
  cover the gateway's address; keep the Docker-bridge range (`172.*`) in it.
- **`invalid_token` / audience or issuer** — the `iss` in the token must equal
  `http://PUBLIC_HOST:8080`; don't open the platform via a host that isn't
  `PUBLIC_HOST`.
- **A G4 backend won't pull** (`pull access denied` / `not found`) — the repos
  are private: `docker login` on the deploy host as the `DOCKERHUB_NAMESPACE`
  owner (or make them public). Also check `DOCKERHUB_NAMESPACE` / `IMAGE_TAG` in
  `.env`, and that `scripts/push-g4-images.sh` has been run.
- **`gateway lb://... 503`** — the target isn't registered in Eureka yet, or it
  advertised a non-resolvable host; confirm it shows in `:8761` with its service name.
