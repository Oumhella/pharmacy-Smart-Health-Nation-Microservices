# Résilience G1 et Health Unifié — `api-gateway`

> Documentation technique pour le rapport final — extensions additives de `api-gateway` (Groupe 1) et intégration avec le jeu de données [`seed/`](../../seed/README.md).

---

## 1. Vue d'ensemble et périmètre

Deux ajouts ciblés ont été intégrés dans `api-gateway` sans modifier les routes `ms-identite-ins` existantes, ni `ms-entrepot-omop` (G3), ni les 11 routes placeholder des autres groupes :

1. **Protection Resilience4j des routes métier G1** (`ms-facturation-amo` et `ms-ia-fraude`) :
   - Timeouts par tentative (`connect-timeout`, `response-timeout`),
   - `CircuitBreaker` dédié par service avec fallback HTTP `503` au format uniforme `ErrorResponse` JSON (`code: "SERVICE_UNAVAILABLE"`, `forward:/fallback/<service>`),
   - `Retry` limité strictement aux méthodes idempotentes (`GET`, `HEAD`).
   - *Hors périmètre :* aucun `RequestRateLimiter` n'a été ajouté sur ces deux routes afin de ne pas introduire de dépendance Redis supplémentaire sur les flux métier G1.
2. **Agrégateur de santé des microservices aval** (`/actuator/health/services` et composant `downstreamServices`) :
   - Sondage parallèle non bloquant (`1500 ms` par service, cache `5 s`),
   - Endpoint public `/actuator/health/services` renvoyant `UP` ou `DEGRADED` en HTTP `200`,
   - Intégration non bloquante dans `/actuator/health` (les sondes Kubernetes `/liveness` et `/readiness` restent `UP`).

---

## 2. Architecture et diagrammes Mermaid

### 2.1 Flux de routage G1 et sondage de santé

```mermaid
flowchart LR
    Client["Client / SPA"] -->|JWT valide| GW["api-gateway :8080"]
    Client -->|Public sans JWT| HS["GET /actuator/health/services"]

    subgraph G1Routes["Routes G1 protégées"]
        FSE["ms-facturation-amo (/api/v1/fse/**)"]
        FRA["ms-ia-fraude (/api/v1/fraude/**)"]
    end

    GW --> FSE
    GW --> FRA
    FSE -->|"CB + TimeLimiter + Retry GET/HEAD"| S2["ms-facturation-amo :8002"]
    FRA -->|"CB + TimeLimiter + Retry GET/HEAD"| S3["ms-ia-fraude :8003"]
    FSE -.->|"5xx / Timeout / Open"| FB["FallbackController -> 503 ErrorResponse JSON"]
    FRA -.->|"5xx / Timeout / Open"| FB

    HS --> DH["DownstreamHealthService (cache 5s, timeout 1500ms)"]
    DH -->|GET /health| S1["ms-identite-ins :8001"]
    DH -->|GET /health| S2
    DH -->|GET /health| S3
    DH -->|"GET /health (read-only, ok -> UP)"| S6["ms-entrepot-omop :8006"]
```

### 2.2 Séquence Circuit Breaker + Retry (GET vs POST)

```mermaid
sequenceDiagram
    actor C as Client (JWT)
    participant GW as Gateway (CircuitBreaker + Retry)
    participant B as Backend G1 (ms-facturation-amo)
    participant FB as FallbackController

    C->>GW: GET /api/v1/fse/sample
    GW->>B: Tentative 1
    B-->>GW: 503 Service Unavailable
    Note over GW: Méthode GET + statut 503 -> Retry (backoff 100 ms)
    GW->>B: Tentative 2
    B-->>GW: 503 Service Unavailable
    Note over GW: Retry (backoff 200 ms)
    GW->>B: Tentative 3
    B-->>GW: 200 OK
    GW-->>C: 200 OK (1 seul appel compté dans le breaker)

    C->>GW: POST /api/v1/fse/pharmacy
    GW->>B: Tentative unique (POST jamais retenté)
    B-->>GW: 503 Service Unavailable
    GW->>FB: forward:/fallback/ms-facturation-amo
    FB-->>C: 503 application/json (ErrorResponse) + Retry-After
```

---

## 3. Protection Resilience4j des routes G1

### 3.1 Politique appliquée (`application.yml`)

Les blocs ajoutés dans [`application.yml`](../src/main/resources/application.yml) sont délimités par des commentaires `# --- G1 ... ---` pour faciliter les fusions avec le code du propriétaire du module :

| Route ID | URI (`lb://` par défaut) | Timeouts tentative | Circuit Breaker & TimeLimiter | Retry |
|---|---|---|---|---|
| `ms-facturation-amo` | `${FACTURATION_SERVICE_URI:lb://ms-facturation-amo}` | `connect: 1000 ms`, `response: 3000 ms` | Instance `ms-facturation-amo` (`TimeLimiter: 10 s`, fallback `/fallback/ms-facturation-amo`) | `GET`, `HEAD` (2 retries, backoff `100ms`/`500ms` ×2) |
| `ms-ia-fraude` | `${FRAUDE_SERVICE_URI:lb://ms-ia-fraude}` | `connect: 1000 ms`, `response: 3000 ms` | Instance `ms-ia-fraude` (`TimeLimiter: 10 s`, fallback `/fallback/ms-ia-fraude`) | `GET`, `HEAD` (2 retries, backoff `100ms`/`500ms` ×2) |

### 3.2 Alignement des timeouts

Le `TimeLimiter` Resilience4j englobe l'ensemble des tentatives Retry. L'inégalité suivante reste respectée :

$$\text{TimeLimiter} > (\text{retries} + 1) \times \text{response-timeout} + \sum \text{backoff}_i$$

Avec les valeurs par défaut : $(2 + 1) \times 3000\text{ ms} + (100 + 200)\text{ ms} = 9300\text{ ms} < 10\text{ s}$ (`CB_TIMEOUT_DURATION`).

### 3.3 Modèle réutilisable pour les autres groupes (copy-paste pattern)

Les 11 routes placeholder et `ms-entrepot-omop` n'ont pas été modifiées. Pour doter une nouvelle route `ms-<service>` de la même protection :

1. **Ajouter la route sous `spring.cloud.gateway.server.webflux.routes` :**

```yaml
- id: ms-<service>
  uri: ${<SERVICE>_SERVICE_URI:lb://ms-<service>}
  predicates:
    - Path=/api/v1/<prefix>/**
  metadata:
    response-timeout: ${<SERVICE>_RESPONSE_TIMEOUT_MS:3000}
    connect-timeout: ${<SERVICE>_CONNECT_TIMEOUT_MS:1000}
  filters:
    - name: CircuitBreaker
      args:
        name: ms-<service>
        fallbackUri: forward:/fallback/ms-<service>
        statusCodes:
          - 500
          - 502
          - 503
          - 504
    - name: Retry
      args:
        retries: ${RETRY_RETRIES:2}
        methods: GET,HEAD
        statuses: BAD_GATEWAY,SERVICE_UNAVAILABLE,GATEWAY_TIMEOUT
        series: ""
        exceptions: java.io.IOException,org.springframework.cloud.gateway.support.TimeoutException
        backoff:
          firstBackoff: ${RETRY_FIRST_BACKOFF:100ms}
          maxBackoff: ${RETRY_MAX_BACKOFF:500ms}
          factor: ${RETRY_BACKOFF_FACTOR:2}
          basedOnPreviousValue: false
```

2. **Déclarer les instances Resilience4j (`circuitbreaker` et `timelimiter`) :**

```yaml
resilience4j:
  circuitbreaker:
    instances:
      ms-<service>:
        base-config: default
  timelimiter:
    instances:
      ms-<service>:
        base-config: default
```

Le contrôleur générique [`FallbackController`](../src/main/java/com/g1/apigateway/web/FallbackController.java) accepte déjà tout nom `[a-z0-9-]{1,64}` sur `/fallback/{service}`.

---

## 4. Health unifié (`/actuator/health/services`)

### 4.1 Fonctionnement

- **Classes ajoutées :**
  - [`DownstreamHealthProperties`](../src/main/java/com/g1/apigateway/config/DownstreamHealthProperties.java) (`platform.health.*`)
  - [`DownstreamHealthService`](../src/main/java/com/g1/apigateway/health/DownstreamHealthService.java)
  - [`DownstreamServicesHealthIndicator`](../src/main/java/com/g1/apigateway/health/DownstreamServicesHealthIndicator.java) (bean nommé `downstreamServices`)
- **Services sondés en parallèle (`GET /health`) :**
  - `ms-identite-ins` (`http://localhost:8001` par défaut)
  - `ms-facturation-amo` (`http://localhost:8002` par défaut)
  - `ms-ia-fraude` (`http://localhost:8003` par défaut)
  - `ms-entrepot-omop` (`http://localhost:8006` par défaut — entrée en lecture seule ; sa réponse `{"status":"ok"}` est normalisée en `"UP"`)
- **Résolution `lb://` quand Eureka est activé :**
  - Si `DOWNSTREAM_HEALTH_USE_DISCOVERY=true` (ou si une variable `HEALTH_*_URI` vaut `lb://<service>`), `DownstreamHealthService` résout l'instance via `ReactiveLoadBalancer.Factory<ServiceInstance>` puis exécute la requête HTTP avec un `WebClient` sans filtre LoadBalancer (évite que `ReactorLoadBalancerExchangeFilterFunction` n'intercepte `http://localhost:...`).
  - Le client HTTP Netty utilise `DefaultAddressResolverGroup.INSTANCE` pour éviter les délais DNS sur `localhost` sous Windows.
- **Sécurité & confidentialité :**
  - `/actuator/health/services` est public (couvert par `/actuator/health/**` dans [`SecurityConfig`](../src/main/java/com/g1/apigateway/security/SecurityConfig.java)) avec `show-details: always`.
  - Chaque service n'expose **que** `status` (`UP` ou `DOWN`) et `latencyMs`. Aucune URL, aucun nom d'hôte, aucun port et aucun message d'exception ne figure dans la réponse JSON ni dans les logs.
- **Isolation de la santé du gateway :**
  - Dans le groupe `services`, `DEGRADED` précède `UP` (`DOWN,OUT_OF_SERVICE,DEGRADED,UP,UNKNOWN`) et est mappé en HTTP `200`.
  - Sur `/actuator/health` racine, `UP` précède `DEGRADED` et `status.http-mapping` reste non défini afin de conserver le mapping par défaut de Spring Boot (`Redis DOWN -> 503`). Les sondes `/actuator/health/liveness` et `/actuator/health/readiness` restent toujours `UP`.
  - Les résultats sont mis en cache en mémoire pendant `5 s` (`DOWNSTREAM_HEALTH_CACHE_TTL`).

### 4.2 Exemple de réponse JSON (`/actuator/health/services`, HTTP 200)

```json
{
  "status": "DEGRADED",
  "components": {
    "downstreamServices": {
      "status": "DEGRADED",
      "details": {
        "ms-identite-ins": { "status": "UP", "latencyMs": 14 },
        "ms-facturation-amo": { "status": "DOWN", "latencyMs": 5 },
        "ms-ia-fraude": { "status": "UP", "latencyMs": 19 },
        "ms-entrepot-omop": { "status": "UP", "latencyMs": 11 }
      }
    }
  }
}
```

---

## 5. Variables d'environnement ajoutées

| Variable | Défaut | Rôle |
|---|---|---|
| `FACTURATION_SERVICE_URI` | `lb://ms-facturation-amo` | URI cible de la route `ms-facturation-amo` |
| `FACTURATION_CONNECT_TIMEOUT_MS` | `1000` | Timeout connexion par tentative (ms) |
| `FACTURATION_RESPONSE_TIMEOUT_MS` | `3000` | Timeout réponse par tentative (ms) |
| `FRAUDE_SERVICE_URI` | `lb://ms-ia-fraude` | URI cible de la route `ms-ia-fraude` |
| `FRAUDE_CONNECT_TIMEOUT_MS` | `1000` | Timeout connexion par tentative (ms) |
| `FRAUDE_RESPONSE_TIMEOUT_MS` | `3000` | Timeout réponse par tentative (ms) |
| `DOWNSTREAM_HEALTH_TIMEOUT` | `1500ms` | Timeout par sonde `/health` |
| `DOWNSTREAM_HEALTH_CACHE_TTL` | `5s` | Durée du cache mémoire des sondes |
| `DOWNSTREAM_HEALTH_USE_DISCOVERY` | `false` | Utilise `lb://` pour les services Eureka (`ms-identite-ins`, `ms-facturation-amo`) |
| `HEALTH_IDENTITY_URI` | `http://localhost:8001` | Cible health `ms-identite-ins` |
| `HEALTH_FACTURATION_URI` | `http://localhost:8002` | Cible health `ms-facturation-amo` |
| `HEALTH_FRAUDE_URI` | `http://localhost:8003` | Cible health `ms-ia-fraude` |
| `HEALTH_ENTREPOT_URI` | `http://localhost:8006` | Cible health `ms-entrepot-omop` |

---

## 6. Comment lancer et tester

### 6.1 Suite automatisée (`api-gateway`)

```powershell
Set-Location api-gateway
.\mvnw.cmd verify
# Attendu : BUILD SUCCESS (Failures: 0, Errors: 0, Skipped: 0)
```

Classes ajoutées :
- [`G1BusinessRoutesResilienceIntegrationTest`](../src/test/java/com/g1/apigateway/resilience/G1BusinessRoutesResilienceIntegrationTest.java) (5 tests) : ouverture du circuit sur 5xx -> fallback `503` au format uniforme `ErrorResponse` (`application/json`, `code: SERVICE_UNAVAILABLE`, `correlation_id`), retry `GET` vs `POST` jamais retenté, timeout + `TimeLimiter`, détail dans `/actuator/health` sans faire tomber le gateway.
- [`DownstreamHealthIntegrationTest`](../src/test/java/com/g1/apigateway/health/DownstreamHealthIntegrationTest.java) (3 tests) : endpoint public, normalisation `"ok"` -> `"UP"`, statut `DEGRADED` en HTTP `200`, aucune fuite d'URL/exception, liveness/readiness à `UP`, parallélisme sous le seuil de timeout.
- [`DownstreamHealthCachingAndDiscoveryTest`](../src/test/java/com/g1/apigateway/health/DownstreamHealthCachingAndDiscoveryTest.java) (1 test) : résolution `lb://` via LoadBalancer + cache `5 s`.

### 6.2 Vérification manuelle en PowerShell

```powershell
# 1. Démarrer Redis (requis uniquement pour les routes identity avec RateLimiter) et la passerelle
Set-Location api-gateway
docker compose up -d
.\mvnw.cmd spring-boot:run

# 2. Dans un autre terminal : interroger la santé unifiée (sans JWT)
Invoke-RestMethod http://localhost:8080/actuator/health/services | ConvertTo-Json -Depth 5

# 3. Vérifier que les sondes Kubernetes restent UP même si les services aval sont arrêtés
Invoke-RestMethod http://localhost:8080/actuator/health/liveness
Invoke-RestMethod http://localhost:8080/actuator/health/readiness
```

---

## 7. Limites connues

- L’agrégateur de santé utilise les URL directes `HEALTH_FRAUDE_URI` et `HEALTH_ENTREPOT_URI` pour ses sondes. La route métier de `ms-ia-fraude` utilise Eureka.
- **11 microservices sans implémentation :** les autres dossiers `ms-*` ne contiennent actuellement que leur `README.md` ; leurs routes restent volontairement inchangées et sans entrée dans `downstreamServices`.
