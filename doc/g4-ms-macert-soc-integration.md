# S3 · maCERT-Santé & SOC (`ms-macert-soc`) : document d'intégration

> **Groupe :** G4 (Gouvernance IA, Cybersécurité & DPI)
> **Service :** `ms-macert-soc` · port `8011` · route gateway `/api/v1/macert/**` · IP Proxmox `192.168.1.14`
> **Version :** 2.4 · décisions arrêtées (v2.4 : un référent par groupe, enregistré sur chacun de ses services ; lecture d'une IA sur la route existante de S1 `GET /api/v1/ai-grc/ai-systems/{aiId}`, classe de risque sur trois niveaux `FAIBLE`, `MOYEN`, `ELEVE` comme S1 et S2, lien `next` de S4 accepté absolu ou relatif ; `ACCES_HORS_ETABLISSEMENT` précisé sur les droits réels de S4 (réceptionniste) ; comptes G1 lus sur les routes existantes de `ms-identite-ins` (plus de route ni de scope nouveaux à créer chez G1), client de connexion `macert-soc` pour le front, routes `GET /moi` et `GET /analystes`, filtre `m2=true` pour la supervision M2 par l'administrateur ; v2.3 : statistiques de supervision `GET /stats` pour le Health Data Hub, lecture seule des comptes G1 par S3 ; v2.2 : pièces jointes, rattachement manuel des alertes, rapport PDF, suivi des recommandations par l'analyste, regroupement sur cible identifiée, assignation à un autre analyste)
> **Destinataires :** équipes G1, G2, G3, G5, et équipes S1, S2, S4 du groupe G4
> **Contrat JSON associé :** [`doc/payloads/g4-ms-macert-soc.json`](payloads/g4-ms-macert-soc.json)
> **Maquette interactive :** [`ms-macert-soc/ui/`](../ms-macert-soc/ui/README.md) (`npm install` puis `npm run dev`) : chaque écran indique l'endpoint qu'il utilise
> **Questions et remarques :** ouvrir une *issue* sur le dépôt commun, ou commenter la Pull Request de G4, avec le préfixe `[G4-S3]`

Ce document est **la référence** pour tout échange avec S3. Il fixe ce que fait S3, comment il communique, et **ce que chaque groupe doit implémenter**. Toutes les décisions y sont arrêtées : il n'y a plus de point ouvert. Si un point est incompatible avec votre service, signalez-le à G4 **avant** de développer ; toute modification passera par une nouvelle version de ce document.

---

## Table des matières

1. [S3 en bref](#1-s3-en-bref)
2. [Décisions arrêtées](#2-décisions-arrêtées)
3. [Ce que S3 fait et ne fait pas](#3-ce-que-s3-fait-et-ne-fait-pas)
4. [Vocabulaire](#4-vocabulaire)
5. [Acteurs et rôles](#5-acteurs-et-rôles)
6. [Place de S3 dans la plateforme](#6-place-de-s3-dans-la-plateforme)
7. [Communication : REST](#7-communication--rest)
8. [Conventions communes (obligatoires)](#8-conventions-communes-obligatoires)
9. [Endpoints exposés par S3](#9-endpoints-exposés-par-s3)
10. [Flux avec G1, S1, S2 et S4](#10-flux-avec-g1-s1-s2-et-s4)
11. [Porte commune des alertes de sécurité](#11-porte-commune-des-alertes-de-sécurité)
12. [Recommandations et référents](#12-recommandations-et-référents)
13. [Ce que chaque groupe doit implémenter](#13-ce-que-chaque-groupe-doit-implémenter)
14. [Exemples de bout en bout](#14-exemples-de-bout-en-bout)
15. [Codes d'erreur](#15-codes-derreur)
16. [Sécurité, données personnelles et conformité](#16-sécurité-données-personnelles-et-conformité)
17. [Environnement, configuration et tests](#17-environnement-configuration-et-tests)
18. [Annexe : listes de valeurs](#18-annexe--listes-de-valeurs)

---

## 1. S3 en bref

**S3 est le centre de réponse aux incidents de cybersécurité du secteur santé** (CERT santé + SOC).

> S3 **reçoit** les incidents de sécurité (déclarés par les RSSI ou envoyés automatiquement par les services), les **qualifie** (sous 4 h, ou 30 min si critique), **alerte S2** si une IA médicale certifiée est en cause (flux **M2**), **enquête** via le journal d'accès de S4 (flux **M4**), **recommande** des corrections aux groupes propriétaires et **suit** chaque incident jusqu'à sa clôture.

**Image simple :** S3 est la **caserne des pompiers** du numérique de santé. Un RSSI ou un service **donne l'alerte** ; l'analyste du CERT **évalue, coordonne et enquête** ; le groupe propriétaire du système touché **répare**, puis confirme.

**Cadre légal :** loi 05-20 (cybersécurité), loi 09-08 (données personnelles, CNDP).

---

## 2. Décisions arrêtées

| # | Sujet | Décision |
|---|---|---|
| D1 | Protocole | **REST** (JSON sur HTTP) pour **tous** les échanges avec S3, via l'api-gateway. **Pas de Kafka pour S3.** |
| D2 | Fiabilité de M2 | **Outbox** dans S3 : la notification est enregistrée en base, puis renvoyée jusqu'à l'accusé de réception de S2 |
| D3 | Porte commune | **Adoptée.** Un seul endpoint, `POST /api/v1/macert/evenements`, un seul format, 7 services sources (§11) |
| D4 | Sources | **Actives :** `ms-identite-ins`, `ms-ia-fraude` (G1) · `ms-mdp-clinique` (S4). **Désactivées (D24) :** `ms-citizen-multilingual`, `ms-pharmacy-sentinel` (G2) · `entrepot-omop` (G3) · `ms-health-data-exchange` (G5) |
| D5 | Proposition de G1 (`POST /api/v1/macert/incidents` pour les alertes de fraude) | **Remplacée** par `/evenements`, limitée aux alertes de **sécurité**. La fraude financière reste chez G1 |
| D6 | Délais de qualification | **4 h** par défaut ; **30 min** si la gravité estimée est `CRITIQUE` |
| D7 | Recommandations | **Adoptées.** S3 recommande, le groupe propriétaire applique et confirme ; clôture impossible tant qu'une recommandation n'est pas confirmée |
| D8 | Référents | **Gérés par S3** : une table de référents (`uid` G1 → groupe, service) administrée dans S3. **Aucun nouveau rôle n'est demandé à G1** |
| D9 | Identification d'un service appelant | Claim **`sub`** du jeton `client_credentials` (égale au `client_id`) ; le `client_id` porte **le nom exact du service** |
| D10 | Vérification de l'IA dans S1 | **Adoptée**, non bloquante : si S1 ne répond pas, M2 part quand même |
| D11 | Route M2 | `POST /api/v1/certification/incidents` sur S2 |
| D12 | M4 | `GET /fhir/v1/mdp/AuditEvent?agent=&date=ge&date=le&_count=100` sur S4 ; période **≤ 31 jours** ; délai d'attente **3 s**, 2 nouvelles tentatives |
| D13 | Regroupement des alertes | Même `compte_uid` **ou** même `cible` identifiée (`NATURE:identifiant`), fenêtre de **2 h**, incident non clos ; l'analyste peut rattacher ou détacher une alerte |
| D14 | Anti-avalanche | Au plus **1 alerte par minute** pour un même couple (compte ou cible, type) ; au-delà, l'émetteur agrège |
| D15 | Idempotence | `Idempotency-Key` **obligatoire** sur tous les POST ; clés conservées **7 jours** |
| D16 | Données | **Aucune** identité de patient ni donnée de santé dans S3 ; champs inconnus refusés |
| D18 | Retour de S2 | S2 informe S3 de sa décision sur le certificat : `POST /api/v1/macert/incidents/{numero}/decisions-s2` (§10.5) |
| D19 | Établissements | Les codes d'établissement des jetons de G1 (claim `etablissements`) sont **la référence unique** ; tout autre fichier (ex. `etablissements.csv` de G3) s'aligne dessus |
| D20 | Suivi des alertes | Un émetteur peut lire ce que sont devenues **ses** alertes : `GET /api/v1/macert/evenements/{id}` |
| D21 | Listes de valeurs | Exposées par `GET /api/v1/macert/referentiels` : les interfaces et les émetteurs ne codent pas les listes en dur |
| D22 | Supervision | S3 expose ses statistiques de synthèse au Health Data Hub (G3) par `GET /api/v1/macert/stats` ; source **`macert`** (une source par service de G4 : un nom par service, jamais un nom commun `gouvernance`) ; jeton de service portant le scope **`stats.read`** (§9.9) |
| D23 | Comptes G1 | S3 **lit** les comptes de G1, sans jamais les modifier ni les copier, sur les **routes existantes** de `ms-identite-ins` (une route par type de compte : `/api/v1/ins/comptes/analystes-cert/{id}`…) : liste des analystes et lecture d'un compte (§10.1). Scope demandé par le client `ms-macert-soc` : **`comptes.lecture`**, scope de lecture seule que G1 accepte sur les `GET` de ces routes (réglage `MACERT_SCOPE_COMPTES`). S3 ne stocke que l'`uid` |
| D24 | Sources actives | Seules les sources de **G1** (`ms-identite-ins`, `ms-ia-fraude`) et de **G4** (`ms-mdp-clinique`) envoient des alertes automatiques. Les sources de G2, G3 et G5 sont **désactivées** (migration V5), sans être supprimées : le super admin peut en réactiver une (`PUT /admin/sources/{service}`). Les incidents de leurs services sont **déclarés par les RSSI** (§9), et leurs **référents** reçoivent les recommandations (§12). Chaque groupe fournit l'`uid` d'un compte G1 existant, que l'administrateur de S3 enregistre comme référent |
| D17 | Truth §4.4 | G4 met à jour le Truth : S3 consomme G1 (authentification), S1 (lecture IA), S4 (M4), produit M2, et reçoit les alertes de la porte commune |

---

## 3. Ce que S3 fait et ne fait pas

### 3.1 Fonctions

| # | Fonction | Détail |
|---|---|---|
| F1 | Déclarer un incident | Par le RSSI d'un établissement (`DECLARANT_HOPITAL`) |
| F2 | Recevoir les alertes des services | Porte commune `/evenements`, création ou regroupement en incidents |
| F3 | Consulter les incidents | Le déclarant voit ceux de son établissement ; l'analyste voit tout |
| F4 | Qualifier | Type, gravité, périmètre ; délai de 4 h, ou 30 min si critique |
| F5 | Signaler les retards | Incident non qualifié après le délai → marqué « en retard » |
| F6 | Notifier S2 (**M2**) | Si `INCIDENT_IA`, gravité `GRAVE` ou `CRITIQUE`, IA identifiée |
| F7 | Enquêter (**M4**) | Journal d'accès de S4 (compte + période) |
| F8 | Recommander | Actions adressées au groupe propriétaire ou à l'établissement |
| F9 | Échanger avec le déclarant | Messages entre le RSSI et l'analyste sur un incident |
| F10 | Classer en fausse alerte | Avec justification |
| F11 | Clôturer | Recommandations confirmées + retour d'expérience |
| F12 | Indicateurs | Volumes, gravités, délais (loi 05-20) ; le RSSI voit ceux de son établissement |

### 3.2 Types d'incidents traités

| Type | Exemple |
|---|---|
| `CYBERATTAQUE` | Intrusion dans le réseau d'un hôpital |
| `RANCONGICIEL` | Serveurs d'imagerie chiffrés à Agadir |
| `FUITE_DONNEES` | Dossiers patients publiés en ligne |
| `COMPTE_COMPROMIS` | Identifiants d'un médecin volés |
| `INDISPONIBILITE` | Système d'un hôpital hors service |
| `HAMECONNAGE` | Faux SMS « Ministère de la Santé » |
| `FAUSSE_ALERTE_PUBLIQUE` | Fausse épidémie annoncée aux citoyens |
| `INCIDENT_IA` | RadioScan ne détecte pas des tumeurs |
| `AUTRE` | Tout autre incident de sécurité |

### 3.3 Ce que S3 ne fait pas

| S3 ne… | C'est le rôle de… |
|---|---|
| suspend **pas** un certificat d'IA | S2 (comité de certification) |
| lit **pas** le contenu d'un dossier médical (seulement le journal d'accès) | S4 |
| bloque **pas** un compte, ne retire **pas** une alerte, ne révoque **pas** un partenaire | Le groupe propriétaire (S3 **recommande**) |
| traite **pas** la fraude financière | G1 (`ms-ia-fraude`, AMO) |
| traite **pas** les alertes sanitaires (épidémies, hausses de ventes) | G2 et autorités de santé |
| stocke **aucune** identité de patient ni donnée de santé | Loi 09-08 |
| utilise **pas** Kafka (Topics A et B) | S4, G3, G5, G1 |

---

## 4. Vocabulaire

| Terme | Signification |
|---|---|
| **CERT** | *Computer Emergency Response Team* : équipe de réponse aux urgences informatiques |
| **SOC** | *Security Operations Center* : centre de surveillance de la sécurité |
| **RSSI** | Responsable de la sécurité des systèmes d'information d'un établissement |
| **Analyste CERT** | Expert cybersécurité de S3 qui qualifie, enquête et coordonne |
| **Incident** | Événement qui menace la sécurité ; regroupe une déclaration et/ou des alertes |
| **Alerte (événement)** | Signal envoyé automatiquement par un service à la porte commune |
| **Qualifier** | Décider si c'est un vrai incident, son type et sa gravité |
| **Recommandation** | Action demandée par S3 à un groupe ou à un établissement |
| **Référent** | Personne d'un groupe qui lit et confirme les recommandations adressées à son service |
| **M2** | Flux S3 → S2 : notification d'un incident grave impliquant une IA certifiée |
| **M4** | Flux S3 → S4 : demande du journal d'accès d'un compte sur une période |
| **Outbox** | Le message est enregistré en base puis renvoyé jusqu'à succès |
| **Idempotence** | Envoyer deux fois la même requête produit un seul effet |

---

## 5. Acteurs et rôles

Les rôles viennent de la claim `roles` du jeton émis par `ms-identite-ins` (G1). S3 utilise aussi les claims `uid`, `etablissements`, `etablissement_actif` et `sub`.

**Établissement actif d'un RSSI.** G1 remplit `etablissement_actif` avec le paramètre `etablissement_id` envoyé sur `/oauth2/authorize` (refusé par G1 s'il n'est pas dans `etablissements`), ou avec l'unique établissement du compte. G1 n'a pas d'écran de choix : quand un RSSI rattaché à plusieurs établissements arrive sans `etablissement_actif`, le front de S3 lui fait choisir son établissement puis redemande un jeton à G1 avec `etablissement_id`. Sans établissement actif, S3 refuse toute donnée au RSSI (`403`).

| Acteur | Identification | Ce qu'il fait dans S3 |
|---|---|---|
| RSSI d'un établissement | Rôle `DECLARANT_HOPITAL` + `etablissement_actif` | Déclare, suit, échange avec l'analyste, confirme les recommandations adressées à son établissement |
| Analyste CERT | Rôle `ANALYSTE_CERT` | Qualifie, enquête, recommande, clôture |
| Administrateur | Rôle `SUPER_ADMIN` | Gère les référents et les sources autorisées ; supervise les notifications M2 ; indicateurs |
| Référent d'un groupe | Tout compte G1 dont l'`uid` est enregistré comme référent dans S3 (D8) | Lit et confirme les recommandations de son service |
| S3 (appels sortants) | Jeton `client_credentials`, `sub = ms-macert-soc` | Appelle S1, S2 (M2), S4 (M4) et lit les comptes G1 (D23) |
| Services sources (G1, S4) | Jeton `client_credentials`, `sub` = nom du service | Envoient leurs alertes à `/evenements` (sources actives seulement, D24) |
| Health Data Hub (G3) | Jeton `client_credentials` du client `entrepot-omop` portant le scope `stats.read` | Collecte les statistiques de supervision (`GET /stats`, §9.9) |

---

## 6. Place de S3 dans la plateforme

```
   Utilisateurs (RSSI, analystes, référents)          Services sources (porte commune)
              │                          ms-identite-ins, ms-ia-fraude (G1) ·
              │                          ms-mdp-clinique (S4)
              │                          (G2, G3, G5 : sources désactivées, D24)
              ▼                                              │
   ┌──────────────────────┐                                 │
   │  api-gateway (G1)    │ ◄───────────────────────────────┘
   │  vérifie le JWT      │
   └──────────┬───────────┘
              │ /api/v1/macert/**
              ▼
   ┌──────────────────────┐   JWKS + jeton système    ┌────────────────────┐
   │   ms-macert-soc (S3) │ ────────────────────────► │ ms-identite-ins G1 │
   │   PostgreSQL         │                           └────────────────────┘
   │                      │ ── M2 (REST + outbox) ──► ms-certification-dm-ia (S2)
   │                      │ ── M4 (GET FHIR) ───────► ms-mdp-clinique (S4)
   │                      │ ── lecture IA (GET) ────► ms-ai-grc (S1)
   └──────────────────────┘
              ▲
              │ Eureka : enregistrement « ms-macert-soc »
   ┌──────────────────────┐
   │ service-registry G1  │
   └──────────────────────┘

   Hors application (contacts humains) : maCERT national (DGSSI), CNDP, opérateurs téléphoniques.
```

**Principe :** S3 **n'appelle aucun service de G2, G3 ou G5**. Ces services **envoient** leurs alertes ; S3 leur adresse des **recommandations**, que leurs référents lisent et confirment.

### 6.1 Relation de S3 avec chaque service de la plateforme

| Groupe | Service | Relation avec S3 | Sens | Détail |
|---|---|---|---|---|
| G1 | `api-gateway` | Point d'entrée de tous les appels vers S3 | → S3 | Route `/api/v1/macert/**`, vérification du JWT, résilience (§13.1) |
| G1 | `service-registry` | Annuaire | S3 → | Enregistrement sous le nom `ms-macert-soc` |
| G1 | `ms-identite-ins` | Authentification + jeton système | S3 → | JWKS, `client_credentials` (§10.1) |
| G1 | `ms-identite-ins` | Source d'alertes + référent | → S3 / S3 → | `ECHECS_CONNEXION`, `CONNEXIONS_MASSIVES`, `COMPTE_BLOQUE`, `JETON_SUSPECT` ; recommandations (suspension, blocage d'IP, OTP) |
| G1 | `ms-ia-fraude` | Source d'alertes + référent | → S3 / S3 → | `COMPTE_COMPROMIS`, `USURPATION` ; pas la fraude financière |
| G1 | `ms-facturation-amo` | Référent uniquement | S3 → | Recommandations (ex. annuler des FSE frauduleuses) |
| G2 | `ms-citizen-multilingual` | Référent (source désactivée, D24) | S3 → | Incidents déclarés par un RSSI ; recommandations (retrait, démenti, information des citoyens) |
| G2 | `ms-pharmacy-sentinel` | Référent (source désactivée, D24) | S3 → | Incidents déclarés par un RSSI ; recommandations (contact de l'officine) |
| G3 | `ms-entrepot-omop` | Référent + supervision (source désactivée, D24) | → S3 / S3 → | Incidents déclarés par un RSSI ; le Health Data Hub collecte `GET /stats` toutes les heures (§9.9) |
| G3 | `ms-recherche` | Référent uniquement | S3 → | Recommandations (bloquer un chercheur, réexamen par le comité) |
| G3 | `ms-ia-complications` | Référent uniquement | S3 → | Recommandations ; un incident sur cette IA se déclare comme `INCIDENT_IA` (pas de M2 : IA non certifiée par S2) |
| G4 | `ms-ai-grc` (S1) | Lecture d'une IA | S3 → | `GET /api/v1/ai-grc/ai-systems/{aiId}` (§10.4) |
| G4 | `ms-certification-dm-ia` (S2) | **M2** + retour de décision | S3 → / → S3 | `POST /api/v1/certification/incidents` (§10.2) ; `POST /api/v1/macert/incidents/{numero}/decisions-s2` (§10.5) |
| G4 | `ms-mdp-clinique` (S4) | **M4** + source d'alertes | S3 → / → S3 | `GET AuditEvent` (§10.3) ; `ACCES_ANORMAL`, `ACCES_HORS_ETABLISSEMENT` |
| G5 | `ms-health-data-exchange` | Référent (source désactivée, D24) | S3 → | Incidents déclarés par un RSSI ; recommandations |
| G5 | `ms-hospital-discharge` | Référent uniquement | S3 → | Recommandations |
| G5 | `ms-medical-scribe` | Référent uniquement | S3 → | Recommandations ; un incident sur le Scribe se déclare comme `INCIDENT_IA` |

**Tous les services**, y compris ceux sans connexion technique, peuvent faire l'objet d'un incident **déclaré par le RSSI** de l'établissement concerné.

**« Référent uniquement »** : le service n'envoie pas d'alertes, mais le référent de son groupe reçoit et confirme les recommandations le concernant (§12).

---

## 7. Communication : REST

| Flux | Technique | Raison |
|---|---|---|
| Écrans → S3 | REST | Question / réponse immédiate |
| S3 → G1 (jetons) | REST (OAuth2) | Standard déjà en place |
| **M2** S3 → S2 | **REST + outbox** | Un seul destinataire ; aucune notification perdue |
| **M4** S3 → S4 | **REST (GET FHIR)** | L'analyste attend le résultat |
| S3 → S1 | REST (GET) | Simple lecture |
| Porte commune → S3 | **REST** | Faible volume ; un seul appel HTTP à coder pour vous |

**Pourquoi pas Kafka :** les échanges avec S3 sont de type question/réponse, le volume est faible, et REST évite d'installer un producteur Kafka dans chaque service. Kafka reste utilisé dans le projet pour les **Topics A et B**, qui ne concernent pas S3.

**Règle pour tout le projet :** REST pour **demander** (une question, une réponse immédiate) ; Kafka pour **diffuser** (plusieurs lecteurs, gros volume).

---

## 8. Conventions communes (obligatoires)

### 8.1 Authentification

| Appelant | Jeton | Vérification par S3 |
|---|---|---|
| Utilisateur | Jeton d'utilisateur émis par `ms-identite-ins` | Signature (JWKS), `iss`, `aud = platform-api`, `exp`, rôle |
| Service | Jeton `client_credentials` émis par `ms-identite-ins` | Signature, `iss`, `aud`, puis selon la route : **`sub` dans la liste des sources autorisées** (`/evenements`), `sub = ms-certification-dm-ia` (`/decisions-s2`), **scope `stats.read`** (`/stats`) |

- S3 **revérifie** le jeton même s'il a déjà été vérifié par la gateway (zéro confiance).
- Les en-têtes du type `X-Actor-*` ou `X-User-*` ne sont **jamais** acceptés comme preuve d'identité.

### 8.2 En-têtes

| En-tête | Obligatoire | Règle |
|---|---|---|
| `Authorization: Bearer <jeton>` | Oui | Sauf `/actuator/health` et `/docs` |
| `Content-Type: application/json` | Oui (POST) | UTF-8 |
| `Idempotency-Key` | **Oui sur tous les POST** | Identifiant unique côté appelant (UUID ou identifiant métier stable) |
| `X-Correlation-ID` | Recommandé | Repris dans la réponse et propagé ; généré par S3 s'il est absent |

### 8.3 Format des données

- JSON, noms de champs en `snake_case`.
- Dates en **ISO 8601 UTC** (`2026-12-03T03:12:00Z`).
- Énumérations en `MAJUSCULES` exactement comme en [§18](#18-annexe--listes-de-valeurs).
- Établissements : codes des jetons de G1 (claim `etablissements`, ex. `CHU_TETOUAN`).
- Comptes : claim `uid` de G1.
- Les codes d'établissement de G1 sont la **référence unique** (D19).
- **Champs inconnus refusés** (`400`).
- Pages : `{ "content": [...], "page": 0, "size": 20, "total": 57 }`.

### 8.4 Erreurs

Corps d'erreur commun, **aligné sur celui de `ms-identite-ins` (G1)** :

```json
{
  "status": 400,
  "error": "Bad Request",
  "code": "VALIDATION_ERROR",
  "message": "Le champ type est obligatoire.",
  "path": "/api/v1/macert/evenements",
  "timestamp": "2026-12-03T03:12:01Z"
}
```

Les appelants doivent se baser sur **`code`** (stable) et non sur `message` (texte lisible, susceptible de changer).

### 8.5 Idempotence

- Clé = `Idempotency-Key` + identité de l'appelant (`sub`).
- Même clé + même contenu → **même réponse**, sans nouveau traitement.
- Même clé + contenu différent → `409 CONFLIT_IDEMPOTENCE`.
- Clés conservées **7 jours**.

### 8.6 Versionnement

- Toutes les routes commencent par `/api/v1/macert`.
- Un ajout de champ **optionnel** n'est pas un changement cassant.
- Un changement cassant passe par `/api/v2/…`, annoncé au moins **2 semaines** à l'avance ; `/v1` reste disponible pendant la transition.

### 8.7 Performance et robustesse

- S3 répond en moins de **1 s** aux requêtes courantes (hors enquête M4).
- Un appelant **ne bloque jamais son propre traitement** si S3 est indisponible (voir [§11.6](#116-comportement-obligatoire-de-lémetteur)).

---

## 9. Endpoints exposés par S3

Préfixe : `/api/v1/macert`. Pagination : `?page=0&size=20&sort=date_declaration,desc` (taille maximale : 100).

### 9.1 Liste

| Méthode | Route | Rôle | Réponse |
|---|---|---|---|
| POST | `/incidents` | `DECLARANT_HOPITAL` | 201 + incident |
| GET | `/incidents?statut=&gravite=&type=&etablissement=&du=&au=&analyste=&en_retard=&m2=` | `DECLARANT_HOPITAL` (son établissement), `ANALYSTE_CERT`, `SUPER_ADMIN` (avec `m2=true` seulement : supervision des notifications M2, sinon `403`) | 200 page |
| GET | `/incidents/{numero}` | idem | 200 détail + historique |
| POST | `/incidents/{numero}/assignation` | `ANALYSTE_CERT` | 200 (corps facultatif, §9.8) |
| POST | `/incidents/{numero}/qualification` | `ANALYSTE_CERT` | 200 (+ M2 si nécessaire) |
| POST | `/incidents/{numero}/fausse-alerte` | `ANALYSTE_CERT` | 200 |
| POST | `/incidents/{numero}/messages` | `DECLARANT_HOPITAL` (son incident), `ANALYSTE_CERT` | 201 |
| GET | `/incidents/{numero}/messages` | idem | 200 |
| POST | `/incidents/{numero}/pieces-jointes` | `DECLARANT_HOPITAL` (son incident), `ANALYSTE_CERT` | 201 (multipart, §9.8) |
| GET | `/incidents/{numero}/pieces-jointes` | idem | 200 liste |
| GET | `/pieces-jointes/{id}` | idem | 200 fichier |
| POST | `/incidents/{numero}/audits` | `ANALYSTE_CERT` | 201 + résultats M4 |
| GET | `/incidents/{numero}/audits` | `ANALYSTE_CERT` | 200 |
| GET | `/incidents/{numero}/notifications-m2` | `ANALYSTE_CERT`, `SUPER_ADMIN` | 200 |
| POST | `/incidents/{numero}/notifications-m2/renvoi` | `ANALYSTE_CERT` | 202 (relance après `ECHEC`) |
| POST | `/incidents/{numero}/recommandations` | `ANALYSTE_CERT` | 201 |
| POST | `/incidents/{numero}/evenements/{evenement_id}` | `ANALYSTE_CERT` | 200 (rattacher une alerte, §9.8) |
| DELETE | `/incidents/{numero}/evenements/{evenement_id}` | `ANALYSTE_CERT` | 200 (détacher : nouvel incident `DECLARE`) |
| POST | `/incidents/{numero}/cloture` | `ANALYSTE_CERT` | 200 |
| GET | `/recommandations?groupe=&service=&statut=&en_retard=` | Référent (son service), `DECLARANT_HOPITAL` (son établissement), `ANALYSTE_CERT` (toutes) | 200 page |
| GET | `/recommandations/{id}` | Référent, `DECLARANT_HOPITAL` (destinataires), `ANALYSTE_CERT` | 200 |
| PATCH | `/recommandations/{id}` | `ANALYSTE_CERT` | 200 (modifier l'action ou l'échéance, ou annuler) |
| POST | `/recommandations/{id}/confirmation` | Référent, `DECLARANT_HOPITAL` | 200 |
| POST | `/evenements` | Jeton système d'une source autorisée | 202 |
| GET | `/evenements?source=&rattache=&du=&au=` | `ANALYSTE_CERT` | 200 page |
| GET | `/evenements/{id}` | La source émettrice (ses alertes seulement), `ANALYSTE_CERT` | 200 |
| POST | `/incidents/{numero}/decisions-s2` | Jeton système `sub = ms-certification-dm-ia` | 200 |
| GET | `/referentiels` | Tout jeton valide (utilisateur ou service) | 200 |
| GET | `/moi` | Tout jeton utilisateur valide | 200 `{ sub, uid, roles, etablissements, etablissement_actif, services_referent: [{ groupe, service }] }` : ce que S3 retient du jeton, dont les services dont le compte est référent (le front en déduit les espaces à ouvrir) |
| GET | `/analystes` | `ANALYSTE_CERT` | 200 `[{ uid, nom }]` : analystes `ACTIF` lus chez G1 (fenêtre « Assigner », §10.1) ; `502 IDENTITE_INDISPONIBLE` si G1 ne répond pas |
| GET | `/indicateurs?du=&au=` | `ANALYSTE_CERT`, `SUPER_ADMIN`, `DECLARANT_HOPITAL` (son établissement) | 200 |
| GET | `/indicateurs/rapport.pdf?du=&au=` | `ANALYSTE_CERT`, `SUPER_ADMIN` | 200 `application/pdf` |
| GET / POST / DELETE | `/admin/referents` | `SUPER_ADMIN` | 200 / 201 / 204 |
| GET / PUT | `/admin/sources` | `SUPER_ADMIN` | 200 |
| GET | `/stats` | Jeton de service portant le scope `stats.read` (Health Data Hub) | 200 (§9.9) |
| GET | `/actuator/health` | Public | 200 |
| GET | `/actuator/prometheus` | Prometheus | 200 |
| GET | `/docs` | Public | Documentation OpenAPI |

### 9.2 Déclarer un incident

```http
POST /api/v1/macert/incidents
Authorization: Bearer <jeton DECLARANT_HOPITAL>
Idempotency-Key: 7f1c2a9e-0b1d-4c55-9a52-3e2f8d10c001
Content-Type: application/json
```

```json
{
  "type": "INCIDENT_IA",
  "titre": "RadioScan : tumeurs non détectées",
  "description": "3 tumeurs confirmées par biopsie non signalées par RadioScan v2.1",
  "date_detection": "2026-12-03T08:30:00Z",
  "gravite_estimee": "GRAVE",
  "ia_id": "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f",
  "perimetre": "Service de radiologie"
}
```

```json
// 201 Created
{
  "numero": "INC-2026-0590",
  "statut": "DECLARE",
  "etablissement_id": "CHU_TETOUAN",
  "date_declaration": "2026-12-03T09:00:00Z",
  "echeance_qualification": "2026-12-03T13:00:00Z"
}
```

Règles :
- `etablissement_id` est **pris dans le jeton** (`etablissement_actif`), jamais dans le corps.
- `ia_id` n'est accepté que pour le type `INCIDENT_IA`.
- `titre` : 200 caractères maximum ; `description` : 4 000 caractères maximum ; **aucune donnée patient**.
- Si `gravite_estimee = CRITIQUE`, l'échéance est de 30 min.

### 9.3 Qualifier

```http
POST /api/v1/macert/incidents/INC-2026-0590/qualification
```

```json
{
  "type": "INCIDENT_IA",
  "gravite": "GRAVE",
  "ia_id": "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f",
  "certificat_id": "CERT-IA-2026-014",
  "perimetre": "CHU de Tétouan, radiologie",
  "justification": "Erreurs de détection confirmées, risque pour les patients"
}
```

```json
// 200 OK
{ "numero": "INC-2026-0590", "statut": "QUALIFIE", "notification_m2": "EN_ATTENTE" }
```

`notification_m2` vaut `NON_APPLICABLE` si les conditions de M2 ne sont pas remplies.

### 9.4 Lancer une enquête (M4)

```http
POST /api/v1/macert/incidents/INC-2026-0594/audits
```

```json
{
  "compte_uid": "1042",
  "debut": "2026-03-01T00:00:00Z",
  "fin": "2026-03-05T23:59:59Z",
  "motif": "Soupçon de compte compromis (alerte ms-ia-fraude)"
}
```

```json
// 201 Created
{
  "audit_id": "AUD-2026-0031",
  "nb_resultats": 200,
  "acces": [
    {
      "date": "2026-03-03T03:12:44Z",
      "action": "R",
      "dossier_ref": "Patient/<référence S4>",
      "etablissement_id": "CHU_TETOUAN",
      "ip": "185.xx.xx.12"
    }
  ]
}
```

Règles : motif obligatoire ; période ≤ 31 jours ; S3 récupère au plus **1 000 accès** par enquête (10 pages de 100) ; aucun contenu médical.

### 9.5 Ajouter une recommandation

```json
// POST /api/v1/macert/incidents/INC-2026-0571/recommandations
{
  "destinataire_type": "GROUPE",
  "groupe": "G1",
  "service": "ms-identite-ins",
  "action": "Suspendre le compte 3305 et révoquer ses jetons",
  "echeance": "2026-12-05T22:00:00Z"
}
```

Pour un établissement : `"destinataire_type": "ETABLISSEMENT", "etablissement_id": "CHU_TETOUAN"` (sans `groupe` ni `service`).

### 9.6 Clôturer

```json
{
  "cause_racine": "Mot de passe réutilisé, sans second facteur",
  "mesures": "Compte suspendu par G1, OTP rendu obligatoire",
  "lecons": "Imposer l'OTP pour tous les comptes médecins",
  "notification_cndp": true,
  "signalement_macert_national": false
}
```

### 9.7 Statuts et transitions

```
DECLARE ──► QUALIFIE ──► EN_TRAITEMENT ──► EN_ATTENTE_CONFIRMATION ──► CLOS
   │
   └──► FAUSSE_ALERTE
```

| De | Vers | Déclencheur |
|---|---|---|
| — | `DECLARE` | Déclaration ou première alerte système |
| `DECLARE` | `QUALIFIE` | Qualification par l'analyste |
| `DECLARE` | `FAUSSE_ALERTE` | Décision de l'analyste (justification) |
| `QUALIFIE` | `EN_TRAITEMENT` | Première action : enquête ou recommandation |
| `EN_TRAITEMENT` | `EN_ATTENTE_CONFIRMATION` | Automatique quand toutes les recommandations sont envoyées et au moins une est `A_FAIRE` |
| `EN_ATTENTE_CONFIRMATION` | `EN_TRAITEMENT` | Une recommandation passe `BLOQUEE` ou une nouvelle est ajoutée |
| `QUALIFIE`, `EN_TRAITEMENT`, `EN_ATTENTE_CONFIRMATION` | `CLOS` | Clôture, si **toutes** les recommandations sont `CONFIRMEE` ou `ANNULEE` |
| Toute autre | — | Refus `422 TRANSITION_INTERDITE` |

### 9.8 Pièces jointes, rattachement des alertes, rapport et rafraîchissement

| Sujet | Règle |
|---|---|
| Assignation | Corps facultatif `{ "analyste_uid": "2215" }` ; absent = l'appelant s'assigne l'incident. L'`uid` doit porter le rôle `ANALYSTE_CERT` (sinon `400 VALIDATION_ERROR`), vérifié auprès de G1 (§10.1, D23). Réassignation possible tant que l'incident n'est ni `CLOS` ni `FAUSSE_ALERTE` ; chaque assignation est tracée. |
| Pièces jointes | `multipart/form-data` ; **20 Mo** par fichier, **10 fichiers** par incident ; extensions `pdf`, `png`, `jpg`, `jpeg`, `txt`, `log`, `csv` ; stockage hors base avec empreinte SHA-256 ; **aucune donnée médicale** (rappel affiché à l'envoi). Le RSSI les ajoute après le `201` de la déclaration, sur le numéro reçu. |
| Rattacher une alerte | `POST /incidents/{numero}/evenements/{evenement_id}` : l'alerte quitte son incident actuel (non clos) ; l'opération est inscrite dans l'historique des deux incidents. |
| Détacher une alerte | `DELETE /incidents/{numero}/evenements/{evenement_id}` : S3 crée un nouvel incident `DECLARE` pour cette alerte (type selon §18.4). Une alerte n'est jamais « orpheline ». |
| Recommandations en retard | « En retard » n'est pas un statut : c'est `A_FAIRE` avec une échéance dépassée. `GET /recommandations?en_retard=true` (analyste) les liste. |
| Rapport | `GET /indicateurs/rapport.pdf?du=&au=` produit le rapport réglementaire (loi 05-20) de la période. |
| Tableau de bord | Le front relit `GET /incidents?statut=DECLARE` et `GET /evenements?du=…` toutes les **10 s** (REST, D1) : ni WebSocket ni Kafka. |
| Historique | Les entrées internes (alertes techniques, enquêtes M4) ne sont pas renvoyées au RSSI. |

### 9.9 Statistiques de supervision (`GET /stats`)

Le Health Data Hub (G3, `ms-entrepot-omop`, client `entrepot-omop`) appelle cette route **toutes les heures** pour l'interface de supervision du super admin système, et historise chaque réponse. S3 calcule lui-même ce qu'il expose : le Hub ne lit jamais la base de S3.

| Sujet | Règle |
|---|---|
| Accès | Jeton `client_credentials` de G1, revérifié par S3, portant le scope **`stats.read`** (scope de service, pas un rôle d'utilisateur). Sans jeton : `401` ; jeton sans ce scope : `403`. |
| Enveloppe | Source `macert` (D22). `{ "source": "macert", "genere_le": "<ISO UTC>", "elements": [ { "code", "libelle", "affichage", "donnees" } ] }` ; `affichage` est facultatif (`kpi`, `courbe`, `barres`, `tableau`, `texte`). |
| Contenu | **Comptages agrégés uniquement** : ni nom, ni INS, ni numéro d'incident, ni établissement. Un `code` garde toujours le même sens ; une nouvelle définition prend un nouveau `code`. |
| Limites | Réponse en moins de **5 s** et de **1 Mo** : les valeurs sont calculées à l'avance et mises en cache. Un élément qui ne peut pas être calculé est **omis**, jamais remplacé par une valeur fausse. |
| Catalogue | 12 éléments : incidents en cours (total et par étape), incidents déclarés sur 30 jours par gravité et par type, incidents par mois, qualifications dans le délai (loi 05-20), délai moyen de qualification, qualifications en retard, part de fausses alertes, alertes reçues par source sur 24 h, recommandations par statut, re-certifications IA demandées à S2. Fiche de chaque élément : [`ms-macert-soc/supervision/g4-ms-macert-soc-supervision-catalogue.md`](../ms-macert-soc/supervision/g4-ms-macert-soc-supervision-catalogue.md) ; réponse complète : [`g4-ms-macert-soc-supervision-stats.json`](../ms-macert-soc/supervision/g4-ms-macert-soc-supervision-stats.json). |

Extrait de réponse :

```json
{
  "source": "macert",
  "genere_le": "2026-12-04T10:00:00Z",
  "elements": [
    { "code": "incidents_ouverts", "libelle": "Incidents en cours", "affichage": "kpi",
      "donnees": { "valeur": 14, "unite": "nombre" } },
    { "code": "incidents_declares_30j_par_gravite", "libelle": "Incidents déclarés sur 30 jours, par gravité",
      "affichage": "barres",
      "donnees": { "categories": ["Faible", "Moyen", "Grave", "Critique"], "valeurs": [9, 15, 10, 4] } }
  ]
}
```

---

## 10. Flux avec G1, S1, S2 et S4

### 10.1 Vers G1

| Appel | But | Détail |
|---|---|---|
| `GET {IDENTITY}/oauth2/jwks` | Vérifier les jetons | Clés en cache, rafraîchies si une clé est inconnue |
| `POST {IDENTITY}/oauth2/token` (`grant_type=client_credentials`) | Jeton système de S3 | Client `ms-macert-soc` ; jeton réutilisé jusqu'à 30 s avant son expiration |
| `GET {IDENTITY}/api/v1/ins/comptes/analystes-cert?page=&size=100&sort=id` | Liste des analystes à qui assigner un incident (`GET /analystes`, fenêtre « Assigner ») | Toutes les pages sont lues (`total_pages`, 10 pages au plus) ; S3 écarte les comptes dont `statut_compte` n'est pas `ACTIF` ; liste gardée **5 min** en cache, jamais en base |
| `GET {IDENTITY}/api/v1/ins/comptes/analystes-cert/{id}` | Vérifier l'analyste à qui un incident est assigné | Un seul appel ; `404` = le compte n'est pas un analyste |
| `GET {IDENTITY}/api/v1/ins/comptes/{route}/{id}` | Vérifier un référent avant de l'enregistrer (`POST /admin/referents`) | Son rôle n'est pas connu : S3 essaie les routes professionnelles dans cet ordre et s'arrête au premier compte trouvé : `analystes-cert`, `declarants-hopital`, `agents-agence`, `admins-pharmacie`, `pharmaciens`, `medecins`, `analystes-fraude`, `agents-amo`, `membres-comite-certification`, `chercheurs`, `membres-comite-recherche`, `receptionnistes` ; jamais `patients` ni `super-admins` |

Ces routes sont celles de `ms-identite-ins`, **sans modification** : réponse `{ "compte": { "id": 2215, "nom": "…", "prenom": "…", "roles": ["ANALYSTE_CERT"], "statut_compte": "ACTIF", … }, … }` dont S3 ne garde que `id` (= `uid`), `prenom` + `nom` (nom affiché), `roles` et `statut_compte` ; listes au format `{ content, page, size, total_elements, total_pages }`. Le jeton système est demandé avec le scope de lecture seule **`comptes.lecture`**, accepté par G1 sur les `GET` de ces routes ; S3 n'appelle que les `GET`. Un `uid` non numérique est inconnu, sans appel.

Règles d'usage des comptes G1 (D23) :

- **Assignation** à un autre analyste : le compte doit être `ACTIF` et porter `ANALYSTE_CERT`, sinon `400 VALIDATION_ERROR`. S'assigner soi-même ne demande aucun appel (le jeton suffit).
- **Référent** (`POST /admin/referents`) : le compte doit exister et être `ACTIF`, sinon `400 VALIDATION_ERROR`. Un compte désactivé ensuite n'a plus de jeton : il ne voit plus rien, sans action de S3.
- **G1 ne répond pas** (délai **3 s**, une nouvelle tentative) : l'opération est refusée avec `502 IDENTITE_INDISPONIBLE` ; rien n'est enregistré sans vérification.

### 10.2 M2 : S3 → S2

**Déclencheur :** qualification avec `type = INCIDENT_IA`, `gravite` ∈ {`GRAVE`, `CRITIQUE`} et `ia_id` renseigné.

```http
POST {S2}/api/v1/certification/incidents
Authorization: Bearer <jeton client_credentials ms-macert-soc>
Idempotency-Key: INC-2026-0590
X-Correlation-ID: <id>
```

```json
{
  "incident_id": "INC-2026-0590",
  "ia_id": "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f",
  "certificat_id": "CERT-IA-2026-014",
  "classe_risque": "ELEVE",
  "gravite": "GRAVE",
  "etablissement_id": "CHU_TETOUAN",
  "date_qualification": "2026-12-03T10:40:00Z",
  "resume": "3 tumeurs confirmées non détectées au CHU de Tétouan"
}
```

```json
// 202 Accepted (réponse attendue de S2)
{ "reference_s2": "DOS-CERT-2026-077" }
```

`classe_risque` vaut `FAIBLE`, `MOYEN` ou `ELEVE` (seules valeurs acceptées par S2), traduit depuis le `riskClass` de S1 (`LOW`, `MEDIUM`, `HIGH`) ; il vaut `null` si S1 n'a pas répondu ou si la classe n'est pas encore validée.

**Outbox :** tentatives à 0 s, 30 s, 1 min, 2 min, 5 min, 10 min, puis toutes les 30 min, jusqu'à **10 tentatives** (environ 3 h). Ensuite le statut passe à `ECHEC` : l'analyste est prévenu et peut relancer (`/notifications-m2/renvoi`).

**Obligations de S2 :** une seule prise en compte d'une même `Idempotency-Key` (rejeu → `202` avec la même `reference_s2`) ; réponse en moins de 2 s ; S2 **décide seul** de la suspension du certificat, puis **informe S3** de sa décision (§10.5).

### 10.3 M4 : S3 → S4

```http
GET {S4}/fhir/v1/mdp/AuditEvent?agent=1042&date=ge2026-03-01T00:00:00Z&date=le2026-03-05T23:59:59Z&_count=100
Authorization: Bearer <jeton client_credentials ms-macert-soc>
X-Correlation-ID: <id>
```

Réponse attendue : un `Bundle` FHIR R4 de type `searchset` contenant des `AuditEvent`, trié par date, avec un lien `next` s'il y a d'autres résultats. Ce lien peut être absolu (forme renvoyée par S4, adresse publique lue dans `X-Forwarded-*` derrière la gateway) ou relatif (`/fhir/v1/mdp/AuditEvent?_count=100&_page=1`) : S3 suit un lien absolu tel quel et complète un lien relatif avec l'adresse de S4.

| Champ FHIR utilisé par S3 | Usage |
|---|---|
| `recorded` | Date de l'accès |
| `action` (C, R, U, D, E) | Type d'accès |
| `agent.who.identifier.value` | `uid` du compte |
| `agent.network.address` | Adresse IP |
| `entity.what.reference` | Référence du dossier (pas son contenu) |
| `source.site` | Code de l'établissement |

**Robustesse :** délai d'attente de 3 s par page, 2 nouvelles tentatives, puis `504 AUDIT_INDISPONIBLE` renvoyé à l'analyste.

**Obligations de S4 :** accepter le jeton `sub = ms-macert-soc` **uniquement** sur la ressource `AuditEvent` ; ne renvoyer **aucun contenu médical** ; **tracer** cette consultation dans son propre journal.

### 10.4 Lecture d'une IA dans S1

```http
GET {S1}/api/v1/ai-grc/ai-systems/3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f
Authorization: Bearer <jeton client_credentials ms-macert-soc>
```

```json
// 200 OK (réponse de S1, AiSystemLookupResponse)
{ "aiId": "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f", "name": "RadioScan", "version": "2.1",
  "organization": "Éditeur RadioScan", "publicSector": true, "riskClass": "HIGH",
  "status": "REGISTERED", "certificationRequired": true, "ownerUid": "4410" }
```

C'est la route existante de `ms-ai-grc`, celle que S2 lit déjà. L'`ia_id` d'un incident doit donc être l'`aiId` (UUID) de S1 pour que la lecture aboutisse. S3 ne garde que `aiId`, `name`, `version`, `riskClass` et `status` ; `riskClass` est traduit : `LOW` → `FAIBLE`, `MEDIUM` → `MOYEN`, `HIGH` → `ELEVE` (classe vide → `null`).

Appel **non bloquant** (délai d'attente de 2 s) : si S1 ne répond pas ou refuse le jeton, M2 part quand même avec `classe_risque: null`.

**À faire chez S1 :** la route n'autorise aujourd'hui que `CHERCHEUR` (propriétaire) et `AGENT_AGENCE` (`SecurityConfig`, puis `requireOwnerOrAgencyAgent`) ; elle doit aussi accepter, en lecture, le jeton système `sub = ms-macert-soc`. S2 lit la même route avec le jeton de l'utilisateur (chercheur ou agent de l'agence) : il n'est pas concerné.

---

### 10.5 Retour de S2 : décision sur le certificat (S2 → S3)

Après l'examen de son comité, S2 informe S3 de sa décision. S3 l'affiche dans l'incident et l'inscrit dans l'historique ; l'analyste peut alors clôturer en connaissance de cause.

```http
POST /api/v1/macert/incidents/INC-2026-0590/decisions-s2
Authorization: Bearer <jeton client_credentials, sub = ms-certification-dm-ia>
Idempotency-Key: DOS-CERT-2026-077-SUSPENDU
```

```json
{
  "reference_s2": "DOS-CERT-2026-077",
  "ia_id": "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f",
  "certificat_id": "CERT-IA-2026-014",
  "decision": "SUSPENDU",
  "date_decision": "2026-12-04T15:00:00Z",
  "commentaire": "Suspension jusqu'à une nouvelle évaluation sur jeu de test scellé"
}
```

```json
// 200 OK
{ "numero": "INC-2026-0590", "decision_s2": "SUSPENDU" }
```

| Règle | Détail |
|---|---|
| Valeurs de `decision` | `EN_EXAMEN`, `MAINTENU`, `SUSPENDU`, `RETIRE` |
| Plusieurs envois | Autorisés (ex. `EN_EXAMEN` puis `SUSPENDU`) ; S3 garde le dernier et l'historique complet |
| Cohérence | `reference_s2` doit correspondre à l'accusé de réception de M2 pour cet incident, sinon `422 REFERENCE_S2_INCONNUE` |
| Statut de l'incident | Inchangé : la décision de S2 n'ouvre ni ne clôture l'incident |
| Fiabilité côté S2 | Envoi non bloquant avec nouvelles tentatives et la même `Idempotency-Key` (§11.6) |

### 10.6 Référentiels (listes de valeurs)

```http
GET /api/v1/macert/referentiels
```

```json
{
  "gravites": ["FAIBLE", "MOYEN", "GRAVE", "CRITIQUE"],
  "types_incident": ["CYBERATTAQUE", "RANCONGICIEL", "..."],
  "sources": {
    "ms-ia-fraude": ["COMPTE_COMPROMIS", "USURPATION"],
    "ms-identite-ins": ["ECHECS_CONNEXION", "CONNEXIONS_MASSIVES", "COMPTE_BLOQUE", "JETON_SUSPECT"]
  },
  "decisions_s2": ["EN_EXAMEN", "MAINTENU", "SUSPENDU", "RETIRE"],
  "statuts_recommandation": ["A_FAIRE", "CONFIRMEE", "BLOQUEE", "ANNULEE"]
}
```

Le contenu complet est celui du §18. Une valeur ajoutée à ces listes n'est pas un changement cassant ; un émetteur ne doit envoyer que les types de **sa** source.

## 11. Porte commune des alertes de sécurité

### 11.1 Principe

- **Un seul endpoint** pour tous les services : `POST /api/v1/macert/evenements`.
- **Un seul format.**
- Les services envoient **uniquement des alertes de sécurité**, pas leurs journaux.
- S3 **regroupe** automatiquement les alertes liées en un seul incident.
- **Sources actives (D24) :** `ms-identite-ins`, `ms-ia-fraude` (G1) et `ms-mdp-clinique` (G4, S4). Les sources de G2, G3 et G5 restent dans le tableau du §11.4 mais sont **désactivées** : leurs alertes sont refusées (`403`) tant que le super admin ne les réactive pas.

### 11.2 Format du message

```json
{
  "source": "ms-ia-fraude",
  "type": "COMPTE_COMPROMIS",
  "gravite_estimee": "GRAVE",
  "date_detection": "2026-12-03T03:12:00Z",
  "compte_uid": "1042",
  "etablissement_id": "CHU_TETOUAN",
  "cible": "FSE",
  "description": "140 FSE en 20 min hors horaires",
  "references": ["FSE-2026-00412", "FSE-2026-00413"]
}
```

| Champ | Obligatoire | Règle |
|---|---|---|
| `source` | Oui | Nom exact du service ; **doit être égal au `sub` du jeton** |
| `type` | Oui | Valeur autorisée **pour cette source** (§11.4) |
| `gravite_estimee` | Oui | `FAIBLE`, `MOYEN`, `GRAVE`, `CRITIQUE` |
| `date_detection` | Oui | ISO 8601 UTC, ni dans le futur ni plus de 7 jours dans le passé |
| `compte_uid` | Si un compte est concerné | `uid` de G1 |
| `etablissement_id` | Si connu | Code d'établissement de G1 |
| `cible` | Oui | Ce qui est visé, au format `NATURE` ou `NATURE:identifiant` (§18.5) |
| `description` | Oui | 1 000 caractères maximum ; **aucune donnée patient** |
| `references` | Non | Identifiants techniques (FSE, échange, alerte) ; 20 au maximum |

### 11.3 Réponse

```json
// 202 Accepted
{ "evenement_id": "EVT-2026-11873", "incident_id": "INC-2026-0594", "regroupe": true }
```

`regroupe: true` : l'alerte a été rattachée à un incident existant (même compte ou même cible dans les 2 dernières heures).

**Suivi d'une alerte par son émetteur :**

```http
GET /api/v1/macert/evenements/EVT-2026-11873
Authorization: Bearer <jeton client_credentials de la source>
```

```json
// 200 OK
{ "evenement_id": "EVT-2026-11873", "source": "ms-ia-fraude", "type": "COMPTE_COMPROMIS",
  "recu_le": "2026-12-03T03:12:02Z", "incident_id": "INC-2026-0594", "statut_incident": "EN_TRAITEMENT" }
```

Une source ne peut lire **que ses propres alertes** (sinon `404`). Elle ne voit pas le reste de l'incident ; les actions qui la concernent lui arrivent sous forme de recommandations (§12).

### 11.4 Types d'événements autorisés par source

| Source | Groupe | Types autorisés | Déclencheurs à implémenter |
|---|---|---|---|
| `ms-identite-ins` | G1 | `ECHECS_CONNEXION` | ≥ 10 échecs en 5 min sur un même compte |
| | | `CONNEXIONS_MASSIVES` | ≥ 100 tentatives en 30 min depuis une même IP |
| | | `COMPTE_BLOQUE` | Compte bloqué automatiquement |
| | | `JETON_SUSPECT` | Jeton rejoué ou utilisé après révocation |
| `ms-ia-fraude` | G1 | `COMPTE_COMPROMIS` | Rafale anormale d'actes sur un compte (ex. ≥ 50 FSE en 30 min, ou hors horaires) |
| | | `USURPATION` | INPE d'un praticien décédé, radié ou hors du territoire |
| `ms-citizen-multilingual` *(désactivée, D24)* | G2 | `FAUSSE_ALERTE_PUBLIQUE` | Alerte diffusée sans la validation humaine prévue |
| | | `HAMECONNAGE` | ≥ 5 signalements citoyens du même message frauduleux en 1 h |
| | | `ABUS_PORTAIL` | Trafic anormal sur le portail public (robots, déni de service) |
| `ms-pharmacy-sentinel` *(désactivée, D24)* | G2 | `ACCES_ANORMAL` | ≥ 20 lectures de dossiers sans délivrance en 1 h pour une officine |
| | | `COMPTE_PARTAGE` | Même compte utilisé depuis 2 officines en moins de 30 min |
| | | `DONNEES_FALSIFIEES` | Remontée de ventes d'une officine inconnue ou incohérente |
| `entrepot-omop` *(désactivée, D24)* | G3 | `EXPORT_ANORMAL` | Export de ≥ 10 000 lignes hors d'un projet autorisé, ou ≥ 5 fois le volume habituel |
| | | `ACCES_NON_AUTORISE` | Tentative de lecture d'un schéma ou de données non autorisés |
| `ms-health-data-exchange` *(désactivée, D24)* | G5 | `PARTENAIRE_INCONNU` | ≥ 3 demandes en 1 h depuis un certificat ou partenaire inconnu |
| | | `ECHANGE_REFUSE` | ≥ 10 échanges refusés en 1 h pour un même partenaire |
| `ms-mdp-clinique` (S4) | G4 | `ACCES_ANORMAL` | ≥ 50 dossiers ouverts en 1 h par un compte, ou ≥ 10 entre 0 h et 5 h |
| | | `ACCES_HORS_ETABLISSEMENT` | Un réceptionniste lit le dossier d'un patient qui n'a aucune consultation dans l'`etablissement_actif` du compte (au plus 1 alerte par compte et par heure) |

Une source désactivée, ou un type non autorisé pour la source, est refusé (`403 FORBIDDEN`). Les seuils sont des **valeurs de départ** ; chaque groupe peut les ajuster dans son service sans changer le contrat.

**Ne jamais envoyer :**
- la fraude financière pure (acte facturé en double) : elle reste chez G1 ;
- les alertes sanitaires (hausse des ventes d'un médicament) : elles relèvent de G2 et des autorités de santé ;
- les journaux complets ou chaque connexion réussie ;
- toute donnée de santé ou identité de patient.

### 11.5 Regroupement

Un incident **déclaré** par un RSSI n'a pas encore d'alerte : il ne reçoit pas d'alerte automatiquement tant que l'analyste n'y en a pas rattaché une (§9.8).


Une alerte rejoint un incident existant si elle concerne **le même `compte_uid` ou la même `cible` identifiée** (forme `NATURE:identifiant` ; `COMPTE` ou `FSE` seuls ne suffisent pas), dans une **fenêtre de 2 h** après une alerte de cet incident, et si l'incident n'est ni `CLOS` ni `FAUSSE_ALERTE`. Sinon, S3 crée un nouvel incident de statut `DECLARE`, avec le type d'incident correspondant (§18.4) et une échéance de qualification calculée sur `gravite_estimee`.

### 11.6 Comportement obligatoire de l'émetteur

1. Détecter la situation dans votre service.
2. Enregistrer l'alerte localement (table outbox ou file), **sans bloquer** le traitement métier.
3. L'envoyer à S3 avec un `Idempotency-Key` **stable** : votre identifiant d'alerte.
4. Si S3 répond `429`, `502`, `503`, `504` ou ne répond pas : renvoyer après 1 min, 5 min, 15 min, puis toutes les heures pendant 24 h, **avec la même clé**.
5. Si S3 répond `400`, `401`, `403` ou `409` : ne pas renvoyer tel quel ; journaliser et corriger.
6. Anti-avalanche : au plus **1 alerte par minute** pour un même couple (compte ou cible, type). Au-delà, agréger dans la `description` (ex. « 37 signalements en 1 h »).

### 11.7 Exemples par groupe

Les exemples de G2, G3 et G5 restent valables si le super admin réactive leur source ; par défaut, seules les sources de G1 et de G4 envoient des alertes (D24).

**G1 · `ms-identite-ins`**
```json
{ "source": "ms-identite-ins", "type": "CONNEXIONS_MASSIVES", "gravite_estimee": "GRAVE",
  "date_detection": "2026-12-04T10:40:00Z", "compte_uid": null, "etablissement_id": null,
  "cible": "IP:185.xx.xx.12",
  "description": "220 tentatives de connexion en 30 min avec 180 CIN différentes depuis la même IP" }
```

**G2 · `ms-citizen-multilingual`**
```json
{ "source": "ms-citizen-multilingual", "type": "FAUSSE_ALERTE_PUBLIQUE", "gravite_estimee": "CRITIQUE",
  "date_detection": "2026-12-05T21:01:00Z", "compte_uid": "3305", "etablissement_id": null,
  "cible": "ALERTE_PUBLIQUE:ALR-2026-118",
  "description": "Alerte diffusée sans validation humaine, région Fès, 12 000 destinataires" }
```

**G2 · `ms-pharmacy-sentinel`**
```json
{ "source": "ms-pharmacy-sentinel", "type": "COMPTE_PARTAGE", "gravite_estimee": "MOYEN",
  "date_detection": "2026-12-05T15:20:00Z", "compte_uid": "5120", "etablissement_id": "PHARMACIE_RABAT_014",
  "cible": "COMPTE",
  "description": "Compte utilisé depuis PHARMACIE_RABAT_014 et PHARMACIE_SALE_007 à 12 min d'intervalle" }
```

**G3 · `ms-entrepot-omop` (client `entrepot-omop`)**
```json
{ "source": "entrepot-omop", "type": "EXPORT_ANORMAL", "gravite_estimee": "GRAVE",
  "date_detection": "2026-12-06T02:15:00Z", "compte_uid": "4410", "etablissement_id": null,
  "cible": "SCHEMA:region_fes",
  "description": "Export de 100 000 lignes en 10 min, hors projet de recherche autorisé" }
```

**G5 · `ms-health-data-exchange`**
```json
{ "source": "ms-health-data-exchange", "type": "PARTENAIRE_INCONNU", "gravite_estimee": "MOYEN",
  "date_detection": "2026-12-06T11:20:00Z", "compte_uid": null, "etablissement_id": null,
  "cible": "PARTENAIRE:CN=hopital-inconnu.example",
  "description": "5 demandes de documents en 40 min depuis un certificat non reconnu" }
```

**G4 · `ms-mdp-clinique` (S4)**
```json
{ "source": "ms-mdp-clinique", "type": "ACCES_ANORMAL", "gravite_estimee": "GRAVE",
  "date_detection": "2026-03-03T03:40:00Z", "compte_uid": "1042", "etablissement_id": "CHU_TETOUAN",
  "cible": "COMPTE",
  "description": "200 dossiers ouverts entre 3 h 00 et 3 h 40" }
```

---

## 12. Recommandations et référents

### 12.1 Principe

S3 ne corrige jamais lui-même. L'analyste adresse une **recommandation** à un **groupe** (service) ou à un **établissement**. Le destinataire applique la mesure puis **confirme**. L'incident ne peut être clos que lorsque **toutes** ses recommandations sont `CONFIRMEE` (ou `ANNULEE` par l'analyste).

### 12.2 Référents

- Chaque groupe désigne **un référent pour tout le groupe** (son correspondant sécurité). L'administrateur de S3 l'enregistre sur **chacun des services** du groupe : une recommandation reste adressée à un service précis, et le référent voit celles de tous ses services. Un référent distinct par service, et un suppléant, sont possibles mais facultatifs.
- Le référent se connecte avec **son compte G1 habituel**, quel que soit son rôle.
- L'administrateur de S3 enregistre son `uid` (`POST /admin/referents`) : `{ "uid": "2047", "groupe": "G1", "service": "ms-identite-ins" }`.
- Un référent ne voit **que** les recommandations de son service : l'action demandée et le contexte minimal (numéro, gravité, échéance), pas le reste de l'incident.
- Pour un **établissement**, le destinataire est le RSSI (`DECLARANT_HOPITAL` de cet établissement) : aucune inscription n'est nécessaire.

### 12.3 Lire ses recommandations

```http
GET /api/v1/macert/recommandations?statut=A_FAIRE
Authorization: Bearer <jeton du référent>
```

```json
{
  "content": [
    {
      "id": "REC-2026-0142",
      "incident_numero": "INC-2026-0571",
      "gravite": "CRITIQUE",
      "groupe": "G1",
      "service": "ms-identite-ins",
      "action": "Suspendre le compte 3305 et révoquer ses jetons",
      "echeance": "2026-12-05T22:00:00Z",
      "statut": "A_FAIRE"
    }
  ],
  "page": 0, "size": 20, "total": 1
}
```

### 12.4 Confirmer ou signaler un blocage

```http
POST /api/v1/macert/recommandations/REC-2026-0142/confirmation
```

```json
{ "statut": "CONFIRMEE", "commentaire": "Compte suspendu à 21:15, jetons révoqués" }
```

`statut` vaut `CONFIRMEE` ou `BLOQUEE` ; le commentaire est obligatoire dans les deux cas. Une recommandation `ANNULEE` ne peut plus être confirmée (`422 TRANSITION_INTERDITE`).

**Détail d'une recommandation :** `GET /api/v1/macert/recommandations/REC-2026-0142` renvoie les mêmes champs que la liste, plus `commentaire`, `confirme_par` et `confirme_le`.

**Modification par l'analyste :** `PATCH /api/v1/macert/recommandations/REC-2026-0142` avec `{ "echeance": "…" }`, `{ "action": "…" }` ou `{ "statut": "ANNULEE", "commentaire": "…" }`. Le destinataire voit la nouvelle version ; chaque modification est inscrite dans l'historique de l'incident.

### 12.5 Échéances par défaut

| Gravité de l'incident | Échéance d'une recommandation |
|---|---|
| `CRITIQUE` | 2 h |
| `GRAVE` | 24 h |
| `MOYEN` | 3 jours |
| `FAIBLE` | 7 jours |

L'analyste peut fixer une autre échéance. Une recommandation en retard est signalée à l'analyste.

### 12.6 Exemples de recommandations

| Destinataire | Exemples |
|---|---|
| G1 | Suspendre un compte, révoquer des jetons, bloquer une IP, imposer un nouveau code OTP, annuler des FSE frauduleuses |
| G2 | Retirer une alerte publique, publier un démenti dans toutes les langues, prévenir les citoyens d'un hameçonnage, contacter une officine |
| G3 | Bloquer l'accès d'un chercheur, faire réexaminer un projet par le comité |
| G5 | Révoquer un partenaire ou un certificat, corriger une configuration d'échange |
| G4 (S1, S2, S4) | Vérifier une IA, renforcer un contrôle d'accès |
| Établissement (RSSI) | Isoler un poste, restaurer des sauvegardes, cesser d'utiliser une IA |

---

## 13. Ce que chaque groupe doit implémenter

### 13.1 G1 (Groupe D) : identité, gateway, assurance

| # | À faire |
|---|---|
| G1-1 | Créer le client `client_credentials` **`ms-macert-soc`** (audience `platform-api`, `sub = ms-macert-soc`) et transmettre son secret à G4 par un canal sûr (jamais dans Git) |
| G1-2 | Créer un client `client_credentials` pour **chaque service source**, avec `client_id` = nom exact du service : `ms-identite-ins`, `ms-ia-fraude`, `ms-mdp-clinique`, ainsi que `ms-certification-dm-ia` (retour de décision S2). **Fait par G1**, y compris les clients de G2 et de G5 (inutilisés tant que leurs sources sont désactivées, D24) ; l'entrepôt garde son client `entrepot-omop` |
| G1-3 | Garantir la stabilité des claims `roles`, `uid`, `etablissements`, `etablissement_actif` (contrat utilisé par S3) |
| G1-4 | Gateway : ajouter `ms-macert-soc` aux instances Resilience4j (circuit breaker, timeout, retry GET/HEAD) et au contrôle de santé des services en aval |
| G1-5 | `ms-identite-ins` : envoyer `ECHECS_CONNEXION`, `CONNEXIONS_MASSIVES`, `COMPTE_BLOQUE`, `JETON_SUSPECT` |
| G1-6 | `ms-ia-fraude` : envoyer `COMPTE_COMPROMIS`, `USURPATION` (pas la fraude financière) |
| G1-7 | Mettre à jour `doc/payloads/EXPECTED-services-transversaux.json` : `journalisation_incident_securite` devient `POST /api/v1/macert/evenements` |
| G1-8 | Désigner le référent du groupe (enregistré sur `ms-identite-ins`, `ms-ia-fraude` et `ms-facturation-amo`) |
| G1-9 | Scope de service `stats.read` attribué au client de l'entrepôt (collecte de supervision, §9.9). **Fait**, sur le client `entrepot-omop` |
| G1-10 | Attribuer au client `ms-macert-soc` le scope de lecture seule **`comptes.lecture`** (lecture des comptes sur les routes existantes, §10.1, D23). Aucune nouvelle route n'est demandée. **Fait par G1** |
| G1-11 | Fournir des comptes de test : 2 `ANALYSTE_CERT`, 1 `DECLARANT_HOPITAL` avec 2 établissements, 1 `AGENT_AGENCE` (référent de test). Pas de `SUPER_ADMIN` sur la plateforme : l'administration de S3 se teste avec le profil dev de G1 |
| G1-12 | Déclarer le client de connexion **public** `macert-soc` dans `identity.frontend-clients` (authorization code + PKCE S256, sans secret, refresh token tourné) avec l'URL de retour exacte `http://localhost:5176/auth/callback` (plus celle du déploiement), et autoriser cette origine dans le CORS de la gateway (`/oauth2/token`, `/oauth2/revoke`, `/api/v1/macert/**`) |

### 13.2 G2 (Groupe B) : pharmacie et citoyen

| # | À faire |
|---|---|
| G2-1, G2-2 | **Aucun code à faire** : les sources `ms-citizen-multilingual` et `ms-pharmacy-sentinel` sont désactivées (D24). Leurs incidents sont déclarés par les RSSI |
| G2-3 | Référent : envoyer à G4 l'`uid` d'un compte G1 existant du groupe, enregistré par l'administrateur de S3 sur les deux services |

### 13.3 G3 (Groupe A) : recherche

| # | À faire |
|---|---|
| G3-5 | Health Data Hub : ajouter `macert=http://<gateway>:8080/api/v1/macert/stats` à `SOURCES_STATS` (le collecteur et le jeton `stats.read` sont déjà en place), et reprendre le catalogue de §9.9 |
| G3-1, G3-2 | **Aucun code à faire** : la source `entrepot-omop` est désactivée (D24) |
| G3-3 | Référent : envoyer à G4 l'`uid` d'un compte G1 existant du groupe, enregistré par l'administrateur de S3 sur `ms-entrepot-omop`, `ms-recherche` et `ms-ia-complications` |
| G3-4 | Facultatif : aligner `etablissements.csv` sur les codes d'établissement de G1 (D19) |

### 13.4 G5 (Groupe E) : échanges et hôpital

| # | À faire |
|---|---|
| G5-1 | **Aucun code à faire** : la source `ms-health-data-exchange` est désactivée (D24) |
| G5-2 | Référent : envoyer à G4 l'`uid` d'un compte G1 existant du groupe, enregistré par l'administrateur de S3 sur `ms-health-data-exchange`, `ms-hospital-discharge` et `ms-medical-scribe` |
| G5-3 | Rappel : l'AI Medical Scribe se **déclare dans S1** ; un incident sur le Scribe se déclare dans S3 comme `INCIDENT_IA` |

### 13.5 Équipes internes de G4

| Équipe | À faire |
|---|---|
| **S2** | ✅ Fait sur `main` : `POST /api/v1/certification/incidents` (§10.2) : idempotence, `202` + `reference_s2`, jeton `sub = ms-macert-soc` |
| **S2** | ✅ Fait sur `main` : envoi de chaque décision du comité à S3, `POST /api/v1/macert/incidents/{numero}/decisions-s2` (§10.5), par une outbox. **Reste :** régler `S3_BASE_URL` (vide par défaut : décisions en attente) et le client G1 `ms-certification-dm-ia` |
| **S4** | ✅ Fait sur `main` : `GET /fhir/v1/mdp/AuditEvent` (§10.3) : paramètres `agent`, `date`, `_count`, pagination `next`, jeton `sub = ms-macert-soc` limité à cette ressource, consultation tracée |
| **S4** | ✅ `ACCES_ANORMAL` fait sur `main`. **Reste :** `ACCES_HORS_ETABLISSEMENT` (§11.4), après l'alignement des codes d'établissement de `organizations.json` sur ceux des affectations des comptes G1 (`CHU-TET-01` n'existe chez aucun compte ; démonstration G1 : `CHU_RABAT`, `CHU_FES`…) |
| **S1** | Accepter le jeton système `sub = ms-macert-soc` en lecture sur `GET /api/v1/ai-grc/ai-systems/{aiId}` (§10.4) |
| **S3** | Livrer `ms-macert-soc` en développement avec bouchons S1/S2/S4 et la documentation `/docs` |
| **G4** | Mettre à jour le Truth §4.4 (D17) |

### 13.6 Règles pour tous les groupes

1. **Un seul format, un seul endpoint** : pas de variante par groupe.
2. **Jamais de donnée de santé ni d'identité de patient** vers S3.
3. **Jeton système obligatoire** pour les appels de service à service, avec `sub` = nom exact du service.
4. **Envoi asynchrone et non bloquant**, nouvelles tentatives avec la **même** `Idempotency-Key`.
5. **Mêmes identifiants partout** : `uid` de G1 pour les comptes, codes d'établissement de G1.
6. **Mêmes énumérations** que [§18](#18-annexe--listes-de-valeurs), sans traduction ni variante.
7. **Prévenir G4** de tout changement touchant ces échanges, avant de le livrer.

---

## 14. Exemples de bout en bout

### 14.1 IA défaillante (M2)

| # | Qui | Action | Appel |
|---|---|---|---|
| 1 | RSSI CHU Tétouan | Déclare un `INCIDENT_IA`, IA RadioScan | `POST /incidents` |
| 2 | Analyste CERT | Qualifie `GRAVE` | `POST /incidents/INC-2026-0590/qualification` |
| 3 | S3 → S1 | Lit la classe de risque : `ELEVE` | `GET {S1}/api/v1/ai-grc/ai-systems/{aiId de RadioScan}` |
| 4 | S3 → S2 | Envoie M2 (outbox) | `POST {S2}/api/v1/certification/incidents` |
| 5 | S2 → S3 | Le comité suspend le certificat ; S2 informe S3 | `POST /incidents/INC-2026-0590/decisions-s2` |
| 6 | Analyste CERT | Recommande à l'établissement de cesser d'utiliser RadioScan | `POST …/recommandations` |
| 7 | RSSI | Confirme | `POST /recommandations/{id}/confirmation` |
| 8 | Analyste CERT | Clôture | `POST …/cloture` |

### 14.2 Compte de médecin piraté (porte commune + M4)

| # | Qui | Action | Appel |
|---|---|---|---|
| 1 | `ms-ia-fraude` (G1) | 140 FSE en 20 min à 3 h → alerte | `POST /evenements` |
| 2 | `ms-mdp-clinique` (S4) | 200 dossiers ouverts la nuit → alerte, regroupée | `POST /evenements` |
| 3 | Analyste CERT | Qualifie `GRAVE`, lance l'enquête | `POST …/qualification`, `POST …/audits` |
| 4 | S3 → S4 | Journal d'accès du compte | `GET {S4}/fhir/v1/mdp/AuditEvent…` |
| 5 | Analyste CERT | Recommande à G1 la suspension ; fuite confirmée → avis CNDP | `POST …/recommandations` |
| 6 | Référent G1 | Suspend le compte et confirme | `POST /recommandations/{id}/confirmation` |
| 7 | Analyste CERT | Clôture | `POST …/cloture` |

### 14.3 Fausse alerte publique

| # | Qui | Action |
|---|---|---|
| 1 | RSSI | Déclare la fausse alerte publique repérée (`POST /incidents`, type `FAUSSE_ALERTE_PUBLIQUE`, `CRITIQUE`) ; la source G2 est désactivée (D24) |
| 2 | `ms-identite-ins` (G1) puis analyste CERT | Échecs de connexion sur le compte émetteur → nouvel incident ; l'analyste **rattache** cette alerte à l'incident déclaré (`POST /incidents/{numero}/evenements/{evenement_id}`, §9.8). Les alertes suivantes du même compte le rejoignent ensuite automatiquement (§11.5) |
| 3 | Analyste CERT | Qualifie `CRITIQUE` en moins de 30 min ; recommande à G2 (retrait + démenti) et à G1 (suspension) |
| 4 | Référents G2 et G1 | Appliquent et confirment |
| 5 | Analyste CERT | Clôture avec retour d'expérience |

### 14.4 Hameçonnage

| # | Qui | Action |
|---|---|---|
| 1 | `ms-identite-ins` (G1) | 220 connexions depuis une IP → `CONNEXIONS_MASSIVES` : incident créé automatiquement |
| 2 | Analyste CERT | Rapproche l'incident des signalements de SMS frauduleux (pas d'alerte automatique de G2, D24) |
| 3 | Analyste CERT | Qualifie `GRAVE` ; signale le faux site au maCERT national (hors application) |
| 4 | Référents G1 / G2 | G1 bloque l'IP et renouvelle les codes ; G2 prévient les citoyens ; confirmations |
| 5 | Analyste CERT | Enquête M4 sur les comptes volés ; fuite confirmée → avis CNDP ; clôture |

---

## 15. Codes d'erreur

| HTTP | Code | Cas | L'appelant doit-il renvoyer ? |
|---|---|---|---|
| 400 | `VALIDATION_ERROR` | Champ manquant, valeur hors liste, champ inconnu, date invalide | Non |
| 401 | `UNAUTHENTICATED` | Jeton absent, expiré, mauvaise audience ou mauvais émetteur | Après un nouveau jeton |
| 403 | `FORBIDDEN` | Rôle insuffisant, source non autorisée, type non autorisé pour la source, `source` ≠ `sub` | Non |
| 404 | `INCIDENT_INCONNU` | Numéro inexistant ou d'un autre établissement | Non |
| 404 | `RECOMMANDATION_INCONNUE` | Identifiant inexistant ou adressé à un autre destinataire | Non |
| 409 | `CONFLIT_IDEMPOTENCE` | Même `Idempotency-Key`, contenu différent | Non |
| 409 | `CONFLIT_VERSION` | Incident modifié entre-temps | Après relecture |
| 422 | `TRANSITION_INTERDITE` | Action impossible dans le statut actuel | Non |
| 422 | `REFERENCE_S2_INCONNUE` | `reference_s2` ne correspond pas à la notification M2 de cet incident | Non |
| 422 | `PERIODE_TROP_LONGUE` | Enquête M4 sur plus de 31 jours | Non |
| 422 | `RECOMMANDATIONS_NON_CONFIRMEES` | Clôture refusée | Non |
| 429 | `TROP_DE_REQUETES` | Limite de débit | Oui, plus tard |
| 502 | `S2_INDISPONIBLE`, `AUDIT_ERREUR` | Réponse invalide du service appelé | Oui, plus tard |
| 502 | `IDENTITE_INDISPONIBLE` | G1 n'a pas répondu lors de la vérification d'un compte (D23) | Oui, plus tard |
| 503 | `SERVICE_INDISPONIBLE` | S3 indisponible (fallback de la gateway) | Oui, plus tard |
| 504 | `AUDIT_INDISPONIBLE` | S4 n'a pas répondu dans le délai | Oui, plus tard |
| 500 | `ERREUR_INTERNE` | Erreur non prévue | Oui, plus tard |

---

## 16. Sécurité, données personnelles et conformité

| Règle | Application |
|---|---|
| Minimisation (loi 09-08) | S3 ne stocke que des identifiants (compte, établissement, IA, références techniques). Aucune identité de patient, aucune donnée de santé |
| Cloisonnement | Un RSSI ne voit que les incidents de son établissement ; un référent ne voit que les recommandations de son service |
| Traçabilité | Chaque action est inscrite dans un historique non modifiable (qui, quand, quoi) |
| Enquête M4 | Motif obligatoire, période ≤ 31 jours, réservée à `ANALYSTE_CERT`, tracée par S3 **et** par S4 |
| Conservation | Incidents et historiques : 5 ans ; résultats d'enquête : 1 an après la clôture ; clés d'idempotence : 7 jours |
| Journaux techniques | Jamais de jeton, de description complète ni d'adresse IP en clair dans les logs |
| Secrets | Secrets des clients OAuth2 en variables d'environnement, jamais dans Git |
| Notification légale | Fuite de données personnelles confirmée → avis à la CNDP (action humaine, tracée à la clôture) |
| Loi 05-20 | Indicateurs : nombre d'incidents, gravités, respect des délais de qualification |
| IA | Le journal d'accès ne contient que des humains ou des systèmes : les IA certifiées n'accèdent pas à S4 (M3 supprimé) |

---

## 17. Environnement, configuration et tests

### 17.1 Adresses

| Service | Nom Eureka | Port | Route gateway |
|---|---|---|---|
| `ms-macert-soc` (S3) | `ms-macert-soc` | 8011 | `/api/v1/macert/**` |
| `ms-certification-dm-ia` (S2) | `ms-certification-dm-ia` | 8010 | `/api/v1/certification/**` |
| `ms-mdp-clinique` (S4) | `ms-mdp-clinique` | 8012 | `/fhir/v1/mdp/**` |
| `ms-ai-grc` (S1) | `ms-ai-grc` | 8009 | `/api/v1/ai-grc/**` |
| `ms-identite-ins` (G1) | `ms-identite-ins` | 8001 | `/oauth2/**`, `/api/v1/ins/**` |
| `api-gateway` (G1) | — | 8080 | `/*` |
| `service-registry` (G1) | — | 8761 | — |

### 17.2 Configuration de S3

| Variable | Valeur par défaut |
|---|---|
| `SERVER_PORT` | `8011` |
| `IDENTITY_JWK_SET_URI` | `http://localhost:8001/oauth2/jwks` |
| `IDENTITY_ISSUER` | `http://localhost:8001` |
| `JWT_AUDIENCE` | `platform-api` |
| `EUREKA_URL` | `http://localhost:8761/eureka/` |
| `MACERT_CLIENT_ID` / `MACERT_CLIENT_SECRET` | `ms-macert-soc` / fourni par G1 |
| `S1_BASE_URL` / `S2_BASE_URL` / `S4_BASE_URL` | `http://localhost:8009` / `8010` / `8012` |
| `MACERT_SOURCES_AUTORISEES` | `ms-identite-ins,ms-ia-fraude,ms-mdp-clinique` (G1 et G4, D24) |
| `MACERT_DELAI_QUALIFICATION` / `_CRITIQUE` | `PT4H` / `PT30M` |
| `MACERT_REGROUPEMENT_FENETRE` | `PT2H` |
| `MACERT_M4_PERIODE_MAX` / `MACERT_M4_TIMEOUT` | `P31D` / `3s` |
| `MACERT_STUBS_ENABLED` | `true` en `dev`/`test` (bouchons pour S1, S2, S4) |

### 17.3 Tester votre intégration

1. **Sans attendre S3 :** utilisez les exemples JSON de ce document et de `doc/payloads/g4-ms-macert-soc.json` dans un bouchon (WireMock) qui répond `202`.
2. **Avec S3 en développement :** envoyez de vraies alertes et vérifiez l'incident créé avec `GET /incidents` (compte analyste de test fourni par G4).
3. **Cas obligatoires à tester de votre côté :**
   - `202` puis même réponse au rejeu de la même `Idempotency-Key` ;
   - `400` sur un champ manquant ;
   - `403` sur un type non autorisé pour votre source ;
   - S3 arrêté : votre service continue et renvoie plus tard.
4. **Documentation interactive :** `GET /docs` sur S3 (OpenAPI).

---

## 18. Annexe : listes de valeurs

### 18.1 Gravité
`FAIBLE` · `MOYEN` · `GRAVE` · `CRITIQUE`

### 18.2 Statut d'un incident
`DECLARE` · `QUALIFIE` · `EN_TRAITEMENT` · `EN_ATTENTE_CONFIRMATION` · `CLOS` · `FAUSSE_ALERTE`

### 18.3 Type d'incident
`CYBERATTAQUE` · `RANCONGICIEL` · `FUITE_DONNEES` · `COMPTE_COMPROMIS` · `INDISPONIBILITE` · `HAMECONNAGE` · `FAUSSE_ALERTE_PUBLIQUE` · `INCIDENT_IA` · `AUTRE`

### 18.4 Type d'événement → type d'incident créé

| Type d'événement | Type d'incident |
|---|---|
| `ECHECS_CONNEXION`, `CONNEXIONS_MASSIVES`, `COMPTE_BLOQUE`, `JETON_SUSPECT`, `COMPTE_COMPROMIS`, `USURPATION`, `COMPTE_PARTAGE` | `COMPTE_COMPROMIS` |
| `ACCES_ANORMAL`, `ACCES_HORS_ETABLISSEMENT`, `ACCES_NON_AUTORISE`, `EXPORT_ANORMAL` | `FUITE_DONNEES` |
| `FAUSSE_ALERTE_PUBLIQUE` | `FAUSSE_ALERTE_PUBLIQUE` |
| `HAMECONNAGE` | `HAMECONNAGE` |
| `ABUS_PORTAIL` | `INDISPONIBILITE` |
| `PARTENAIRE_INCONNU`, `ECHANGE_REFUSE`, `DONNEES_FALSIFIEES` | `CYBERATTAQUE` |

L'analyste peut changer le type lors de la qualification.

### 18.5 Nature de la cible
`COMPTE` · `IP:<adresse>` · `FSE` · `ALERTE_PUBLIQUE:<id>` · `SCHEMA:<nom>` · `ECHANGE:<id>` · `PARTENAIRE:<identifiant>` · `PORTAIL` · `OFFICINE:<code>`

### 18.6 Statut d'une notification M2
`EN_ATTENTE` · `ENVOYE` · `ACQUITTE` · `ECHEC` · `NON_APPLICABLE`

### 18.7 Recommandations
Statut : `A_FAIRE` · `CONFIRMEE` · `BLOQUEE` · `ANNULEE`
Destinataire : `GROUPE` · `ETABLISSEMENT`

### 18.8 Décision de S2
`EN_EXAMEN` · `MAINTENU` · `SUSPENDU` · `RETIRE`

### 18.9 Groupes
`G1` (Groupe D) · `G2` (Groupe B) · `G3` (Groupe A) · `G4` (nous) · `G5` (Groupe E)

---

*Document maintenu par le groupe G4. Toute modification fait l'objet d'une nouvelle version, annoncée à tous les groupes.*
