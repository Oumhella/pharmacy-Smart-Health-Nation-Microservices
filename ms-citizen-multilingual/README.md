# ms-citizen-multilingual

| Information | Valeur |
| :--- | :--- |
| Service Name | `ms-citizen-multilingual` |
| Groupe | G2 — Veille Sanitaire & Citoyens |
| Rôle fonctionnel | Diffusion d'alertes territoriales validées et interfaces citoyennes multilingues (Arabe, Darija, Amazigh, Français) avec gestion du consentement. |
| IP Proxmox | `192.168.1.12` |
| Port | `8005` |
| Route API Gateway | `/api/v1/citizen/**` |

## Stack

- Python 3.12+ / FastAPI / Pydantic Settings / Uvicorn
- PostgreSQL 16 + pgvector (`vector(384)`, similarité cosinus), driver `pg8000`
- React + TypeScript + Vite pour le portail citoyen
- Docker Compose : service applicatif + `citizen-postgres` + frontend

## Démarrage local

```powershell
Copy-Item .env.example .env
py -3.13 -m venv .venv
\.venv\Scripts\python -m pip install -r requirements-dev.txt
\.venv\Scripts\python -m uvicorn app.main:app --reload --port 8005
```

Sans `DATABASE_URL`, le service utilise des stores mémoire : tests et démo
fonctionnent hors ligne. Documentation OpenAPI : `http://localhost:8005/docs`.
Le contrat versionné est disponible dans [`docs/openapi.yaml`](docs/openapi.yaml).
Portail frontend : `http://localhost:5173`.

## Démarrage Docker

```powershell
Copy-Item .env.example .env
docker compose up --build
```

`citizen-postgres` applique `db/init.sql` au premier démarrage. Le service y est
raccordé automatiquement via `DATABASE_URL` ; en cas d'échec PostgreSQL, il
retombe sur la mémoire avec un avertissement dans les logs.

## Endpoints

| Méthode | Chemin | Rôle |
| :--- | :--- | :--- |
| GET | `/health`, `/ready`, `/info` | Supervision |
| GET | `/api/v1/citizen/pharmacies` | Contrat Pharmacy Sentinel (liste vide tant que l'adaptateur n'est pas branché) |
| GET | `/api/v1/citizen/medications?query=...` | Catalogue public (idem) |
| GET | `/api/v1/citizen/alerts` | Alertes validées et publiées uniquement |
| POST | `/api/v1/citizen/subscriptions` | Abonnement consenti (`PENDING_VERIFICATION`) |
| DELETE | `/api/v1/citizen/subscriptions/{id}` | Retrait du consentement (`204` / `404`) |
| POST | `/api/v1/citizen/channels/sms` | Envoi SMS **simulé**, numéro validé mais jamais conservé |
| POST | `/api/v1/citizen/channels/notifications` | Notifications **simulées** vers les abonnements de la province |
| POST | `/api/v1/citizen/assistant/chat` | Assistant RAG avec refus et sources citées |
| GET | `/api/v1/citizen/assistant/sources` | Documents indexés (APPROVED_CANDIDATE / VALIDATED_PUBLIC) |
| GET | `/api/v1/citizen/auth/config` | Contrat OIDC fourni au frontend d'authentification G1 |
| GET | `/api/v1/citizen/auth/me` | Validation du JWT G1 et lecture des claims (`401` sans token) |

Les canaux sont volontairement simulés (`status = SIMULATED`) : aucun SMS ou
e-mail réel n'est envoyé. Les adaptateurs Pharmacy Sentinel et alertes restent
des contrats de base et renvoient une liste vide plutôt que des données inventées.

## Authentification G1

Le portail citoyen ne réimplémente pas l'authentification. Le groupe G1 possède
le frontend de connexion et le gateway. Lorsqu'un access token Bearer est
présent, ce service peut le vérifier avec l'issuer et le JWKS de `ms-identite-ins`
(`IDENTITY_ISSUER`, `IDENTITY_JWKS_URL`, `JWT_AUDIENCE`). Les endpoints publics
restent accessibles sans session ; `/api/v1/citizen/auth/me` sert de point de
contrôle et de smoke test d'intégration.

## IA et RAG

Chaîne de l'assistant (`app/ai/`) :

1. **Garde-fou** : diagnostic, prescription, posologie, traitement, dossiers
   patients → refus multilingue, sans appel au modèle.
2. **Embedding** de la question (384 dimensions).
3. **Recherche vectorielle** dans les documents `docs/rag/` approuvés
   (`knowledge-manifest.json`), avec `RAG_TOP_K` et `RAG_MIN_SCORE`.
4. **Génération** Groq si `AI_PROVIDER=groq` et `GROQ_API_KEY` sont définis,
   sinon provider extractif local hors ligne.
5. **Sources citées** renvoyées par l'API et affichées dans l'assistant.

Les documents de conception (`status: DESIGN`) sont exclus de l'ingestion. Un
score insuffisant produit un refus explicite plutôt qu'une réponse inventée.

Embeddings :

- `EMBEDDING_PROVIDER=hashing` (défaut) : déterministe, hors ligne, sans
  dépendance ; `RAG_MIN_SCORE=0.15`.
- `EMBEDDING_PROVIDER=fastembed` : modèle multilingue réel
  (`intfloat/multilingual-e5-small`), à installer avec l'extra
  `.[embeddings]` ; remonter alors `RAG_MIN_SCORE` vers `0.70`.

## Tests

```powershell
\.venv\Scripts\python -m pytest -q
```

Les tests couvrent la santé du service, le contrat OpenAPI, les garde-fous,
la recherche avec sources, le refus hors périmètre, le cycle de vie des
abonnements, les canaux simulés et le déterminisme des embeddings.

## Documentation du projet et du RAG

- [Catalogue des endpoints](docs/rag/source-catalog.md)
- [Capacités du portail](docs/rag/site-capabilities.md)
- [Périmètre du chatbot Groq + RAG](docs/rag/chatbot-scope.md)
- [Manifest des sources RAG](docs/rag/knowledge-manifest.json)
