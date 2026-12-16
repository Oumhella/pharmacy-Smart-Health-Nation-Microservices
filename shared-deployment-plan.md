# Plan de déploiement partagé — Smart Health Nation

> Document de coordination entre les 5 groupes pour le déploiement Proxmox.
> Version initiale, à ratifier par les 5 coordinateurs.
>
> **Tel que déployé le 2026-12-12.** Le plan de contrôle ne tient pas sur quatre LXC.
> Eureka (`:8761`), la gateway (`:8080`), `ms-identite-ins` (`:8001`) et Kafka (`:9092`)
> tournent sur **une** machine, `172.16.1.241` (LXC G1, hostname `service-registry`).
> Les adresses `.242`, `.243` et `.244` de ce document ne sont pas utilisées.
> L'émetteur des jetons (`iss`) est l'URL de la gateway, `http://172.16.1.241:8080`,
> pas l'URL d'identité. Les clés JWKS restent sur l'identité :
> `http://172.16.1.241:8001/oauth2/jwks`.
> Le détail opérationnel G4 (ce qui est vérifié, ce qui reste, les données
> fabriquées à la main) est dans `G4-DEPLOY-RUNBOOK.md`.

---

## 1. Thèse

Chaque groupe déploie ses propres services sur son nœud Proxmox, en LXC avec
Docker. Un **plan de contrôle central** sur le nœud `Control` (`172.16.1.231`)
porte les 4 services bootstrap communs — Eureka, API Gateway,
`ms-identite-ins`, Kafka — à des **IPs statiques** connues de tous. Les
groupes s'y raccordent par variables d'environnement. Les nœuds Proxmox
restent indépendants (pas de cluster).

---

## 2. Architecture LAN

Subnet `172.16.1.0/24`, gateway `172.16.1.1`, DNS `8.8.8.8`.

**Plan de contrôle** — une seule machine, `172.16.1.241` (LXC G1, hostname
`service-registry`). Le tableau à quatre IP (`.241`–`.244`) était le plan
d'origine ; il n'a pas été déployé ainsi.

| Service | Adresse réelle | Port |
|---|---|---|
| `service-registry` (Eureka) | `http://172.16.1.241:8761` | 8761 |
| `api-gateway` | `http://172.16.1.241:8080` | 8080 |
| `ms-identite-ins` | `http://172.16.1.241:8001` | 8001 |
| Kafka broker | `172.16.1.241:9092` | 9092 |

**Nœuds de groupe** :

| Groupe | Nœud | IP hôte | Services (indicatif) |
|---|---|---|---|
| G1 | `pve-g1` | `172.16.1.232` | `ms-facturation-amo`, `ms-ia-fraude` |
| G2 | `pve-g2` | `172.16.1.233` | Pharmacy Sentinel |
| G3 | `pve-g3` | `172.16.1.234` | `ms-entrepot-omop`, `ms-recherche`, `ms-ia-complications` |
| G4 | `pve-g4` | `172.16.1.235` | `ms-ai-grc`, `ms-certification-dm-ia`, `ms-macert-soc`, `ms-mdp-clinique` |
| G5 | `pve-g5` | `172.16.1.236` | `ms-health-data-exchange`, `ms-medical-scribe`, `ms-hospital-discharge` |

**Un seul LXC de service par groupe suffit.** Chaque groupe fait tourner tous
ses services (conteneurs Docker) dans un **unique LXC par nœud**, à **IP statique**
sur le LAN — configurée par le coordinateur du nœud, hors plage DHCP. L'IP statique
(au lieu du DHCP) évite que l'adresse annoncée à Eureka ne dérive à un reboot, puisque
les LXC sont en `onboot=1`.

| Groupe | Nœud (hôte, fixe) | LXC de service (IP statique) |
|---|---|---|
| G1 | `172.16.1.232` | `172.16.1.221` |
| G2 | `172.16.1.233` | `172.16.1.222` |
| G3 | `172.16.1.234` | `172.16.1.223` |
| G4 | `172.16.1.235` | `172.16.1.224` |
| G5 | `172.16.1.236` | `172.16.1.225` |

Les IP hôtes `.232–.236` sont les nœuds Proxmox eux-mêmes et ne changent pas ; l'IP
du LXC est une adresse distincte sur le même bridge. Un groupe qui aurait vraiment
besoin d'isoler un service lourd (p. ex. `ms-mdp-clinique` sur G4) peut ajouter un
second LXC sur l'adresse libre suivante — mais ce n'est pas requis.

---

## 3. Compose de déploiement par groupe

**Flux (à partir du vendredi après-midi, fin du développement)** :
1. Chaque groupe pousse son travail sur le repo de classe.
2. Chaque fork fait un sync sur sa `main` pour récupérer le travail de tous.
3. Chaque groupe ajoute un `deploy-compose.yml` à la racine de la `main`
   de son fork.
4. Sur le nœud Proxmox du groupe : `git clone` du fork, puis
   `docker compose up` depuis la racine.

Le `deploy-compose.yml` du plan de contrôle vit à la racine de la `main`
du **repo de classe** (upstream).

**Contient** (par groupe) : les services du groupe + leurs sidecars propres
(bases de données, MinIO, etc.).

**Ne contient pas** : `service-registry`, `api-gateway`, `ms-identite-ins`,
Kafka — ils tournent sur le plan de contrôle.

**Règles communes — à appliquer dans _chaque_ `deploy-compose.yml` de groupe** :
- `restart: unless-stopped` sur chaque service.
- LXC en `onboot=1` (`pct set <vmid> --onboot 1`) pour survivre à un reboot.
- Les variables d'environnement surchargent les URLs par défaut (§4) vers
  les IPs du plan de contrôle.
- **IP annoncée à Eureka** : par défaut Spring Boot annonce l'IP du bridge
  Docker (`172.17.x`), injoignable depuis les autres machines. Forcer
  l'annonce de l'IP du LXC (le `172.16.1.x` sur le LAN) depuis le shell
  du LXC, avant `docker compose up` :
  ```bash
  export EUREKA_INSTANCE_IP_ADDRESS=$(ip -o -4 addr show eth0 | awk '{print $4}' | cut -d/ -f1)
  ```
  Et le `docker-compose.yml` passe la variable au conteneur. Avec l'IP statique
  du LXC (§2), cette valeur est désormais stable d'un reboot à l'autre.
- **Réseau Docker : bridge + publication de port.** Chaque service applicatif
  publie son port sur l'`eth0` du LXC via `ports:`. Règle à respecter :
  **port publié = port annoncé à Eureka = unique dans le LXC** (critique pour G4,
  qui regroupe 4 services dans un même LXC). Annoncer la bonne IP ne suffit pas :
  sans `ports:`, le service s'enregistre dans Eureka avec une adresse `172.16.1.x`
  correcte mais **injoignable**, et la gateway comme les services pairs échouent
  à l'atteindre.
  ```yaml
  services:
    ms-facturation-amo:
      ports:
        - "8081:8081"        # hôte (eth0 du LXC) : conteneur — = port annoncé à Eureka
      environment:
        EUREKA_INSTANCE_IP_ADDRESS: ${EUREKA_INSTANCE_IP_ADDRESS}
  ```
- **Sidecars internes, non publiés.** Les dépendances propres au groupe
  (Postgres, Mongo, MinIO…) restent sur le réseau interne du compose, **sans**
  `ports:` — elles ne traversent jamais les machines et sont jointes par leur nom
  de service compose. Seuls les services applicatifs (ceux qui s'enregistrent sur
  Eureka / sont routés par la gateway) sont publiés.

---

## 4. Contrat partagé

Les 5 groupes s'engagent sur **la ligne** (IPs, noms de variables, noms de
topics), pas sur le YAML de chacun.

### 4.1 IPs du plan de contrôle
Celles du §2 — à graver dans les `.env` et les `docker-compose` de chaque
groupe.

### 4.2 Variables d'environnement

Standard partagé, aligné sur ce qui tourne déjà dans `ms-identite-ins`,
`ms-facturation-amo`, `api-gateway`, et `ms-mdp-clinique/conventions.md` §12 :

| Variable | Valeur plan de contrôle |
|---|---|
| `EUREKA_CLIENT_SERVICE_URL_DEFAULTZONE` | `http://172.16.1.241:8761/eureka/` |
| `IDENTITY_ISSUER` | `http://172.16.1.241:8080` (l'URL de la gateway, pas celle d'identité) |
| `IDENTITY_JWK_SET_URI` | `http://172.16.1.241:8001/oauth2/jwks` |
| `IDENTITY_AUDIENCE` | `platform-api` |
| `IDENTITY_TOKEN_URI` | `http://172.16.1.241:8080/oauth2/token` |
| `KAFKA_BOOTSTRAP_SERVERS` | `172.16.1.241:9092` |
| `EUREKA_INSTANCE_IP_ADDRESS` | IP LXC, exportée au boot (§3) |

### 4.3 Noms de topics Kafka

| Topic | Producteur(s) | Consommateur(s) | Nom proposé |
|---|---|---|---|
| A | `ms-mdp-clinique` | `ms-entrepot-omop` | `g4.dossier.research-consented` |
| B | `ms-medical-scribe`, `ms-hospital-discharge`, `ms-health-data-exchange` | `ms-mdp-clinique`, `ms-facturation-amo` | `g5.discharge.finalized` ✅ |
| C | `ms-pharmacy-sentinel` | `ms-mdp-clinique` | `g2.dispensation.private.completed` et `g4.dispensation.public.completed` |

> **Topic B — contrat G5 (implémenté et testé).** Nom confirmé : `g5.discharge.finalized`
> — publication du dossier médical final après confirmation du départ du patient.
> Event type `g5.discharge.final-bundle.finalized`, `schemaVersion` 1. Payload JSON :
> `eventId`, `eventType`, `schemaVersion`, `occurredAt`, `dischargeId`, `bundle` (FHIR R4).
> Livraison **at-least-once** → déduplication par `eventId` côté consommateur
> (`ms-mdp-clinique`, `ms-facturation-amo`). DLQ : `g5.discharge.finalized.dlq`.

Chaque topic a son `<topic>.dlq` (même nombre de partitions). Le broker ne
crée pas les topics automatiquement — à faire par le groupe producteur ou
par le coordinateur du plan de contrôle.

**Configuration du broker (plan de contrôle — image `apache/kafka`, broker unique).**
Deux réglages à graver dans le `deploy-compose.yml` du plan de contrôle :

- **Adresse annoncée.** Comme pour Eureka, le broker doit annoncer son **IP LAN**,
  sinon les producteurs/consommateurs des autres machines se connectent une fois
  (bootstrap sur `172.16.1.241:9092`) puis échouent, le broker leur ayant renvoyé son
  adresse interne de conteneur. Publier aussi le port. Valeur en service le 2026-12-12 :
  ```yaml
  environment:
    KAFKA_LISTENERS: PLAINTEXT://0.0.0.0:9092
    KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://172.16.1.241:9092
    KAFKA_AUTO_CREATE_TOPICS_ENABLE: "false"
  ports:
    - "9092:9092"
  ```
- **Facteur de réplication = 1.** Avec un seul broker, le RF par défaut (3) est
  impossible à satisfaire : le broker ne peut pas créer `__consumer_offsets`, et
  le premier commit d'offset d'un consumer group casse. Forcer RF 1 sur les topics
  internes :
  ```yaml
  environment:
    KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: "1"
    KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR: "1"
    KAFKA_TRANSACTION_STATE_LOG_MIN_ISR: "1"
    KAFKA_DEFAULT_REPLICATION_FACTOR: "1"
  ```

Chaque topic ci-dessus **et son `.dlq`** se crée explicitement avec
`--replication-factor 1`, p. ex. :
```bash
kafka-topics.sh --bootstrap-server 172.16.1.241:9092 --create \
  --topic g4.dossier.research-consented --partitions 3 --replication-factor 1
kafka-topics.sh --bootstrap-server 172.16.1.241:9092 --create \
  --topic g4.dossier.research-consented.dlq --partitions 3 --replication-factor 1
```
Même chose pour `g5.discharge.finalized`, `g2.dispensation.private.completed` et
`g4.dispensation.public.completed`, chacun avec son `.dlq`. Le script du dépôt
est `scripts/create-kafka-topics.sh`. Broker de démo, sans redondance, par conception.

### 4.4 Port map des services

Chaque coordinateur fournit la liste `service → port` de son groupe, pour
que les routes de gateway soient correctes.

---

## 5. Qui fait quoi d'ici le dry-run

**Par coordinateur de groupe** :
- [ ] Fork du monorepo à jour avec `main`.
- [ ] `deploy-compose.yml` fork-local prêt, testé localement contre un stub
  du plan de contrôle.
- [ ] Liste `service → port` fournie pour §4.4.
- [ ] Images de base pré-pullées sur le nœud (`eclipse-temurin:21-jre`,
  `postgres:16`, `mongo:7`, `minio/minio`, image Kafka retenue) pour éviter
  les pulls DockerHub le jour J.
- [ ] LXC du nœud en `onboot=1`.

**Co-responsables du plan de contrôle** (G1 + un co-responsable d'un autre
groupe) :
- [x] Plan de contrôle sur **une** machine, `172.16.1.241` (les quatre LXC `.241`–`.244` n'ont pas été créés).
- [ ] Images des 4 services bootstrap buildées ou pullées.
- [ ] Topics Kafka créés sur le broker avec leurs `.dlq` (tous en
  `--replication-factor 1`, cf. §4.3).

---

## 6. Ordre de boot et soak

**Boot du dry-run** :
1. `Control` d'abord — `service-registry` → `ms-identite-ins` →
   `api-gateway` → Kafka (ordre interne du `docker-compose` du plan de
   contrôle).
2. Vérifier, tout sur `172.16.1.241` : Eureka `:8761`, gateway `:8080`,
   JWKS `:8001/oauth2/jwks`, Kafka `:9092`. L'émetteur annoncé par la gateway
   doit être `http://172.16.1.241:8080`.
3. Chaque groupe lance son `deploy-compose.yml` et vérifie son inscription
   sur Eureka.
4. Tests des scénarios 2 (consultation), 5 (portail patient), 7 (pharmacie)
   de bout en bout.

**Entre le dry-run et la démo** :
- Machines allumées, Ethernet branché, LXC en `onboot=1`.
- Correctifs par `git pull && docker compose up -d --build <svc>` sur le
  nœud concerné. Pas de redémarrage de machine sans raison.

---

*Document ratifié par les 5 coordinateurs — à mettre à jour si une décision bouge.*

*Mise à jour 2026-12-09 — corrections réseau/Kafka : (§2) un LXC de service unique
à IP statique par groupe ; (§3) règles communes à tous les `deploy-compose.yml` —
bridge + publication de port, sidecars internes ; (§4.3) configuration du broker
Kafka — adresse annoncée sur l'IP LAN et facteur de réplication = 1 (broker unique) ;
(§4.3) topic B renommé `g5.discharge.finalized` (contrat G5 implémenté et testé).*

*Mise à jour 2026-12-12 — déploiement réel : un seul plan de contrôle
(`172.16.1.241`) pour Eureka, la gateway, l'identité et Kafka ; `iss` = URL de
la gateway ; Topic C = `g2.dispensation.private.completed` et
`g4.dispensation.public.completed`. Suite G4 : `G4-DEPLOY-RUNBOOK.md`.*
