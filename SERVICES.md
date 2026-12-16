# Catalogue des services — Smart Health Nation

Ce document présente **le rôle de chaque microservice** de la plateforme *Maroc Smart
Health Nation 2030* : à quoi il sert, ce qu'il fait, son port et sa route d'entrée.
C'est la vue « métier » de la plateforme ; pour l'architecture, les conventions de
nommage et le déploiement, voir [`README.md`](README.md) et
[`RUN-CENTRALIZED.md`](RUN-CENTRALIZED.md). Chaque service est joignable **à travers la
passerelle** (`api-gateway`, port `8080`) sur sa route.

---

## G1 — Identité, Facturation & Fraude

*À compléter par le groupe 1.* Services : `api-gateway`, `service-registry`,
`ms-identite-ins`, `ms-facturation-amo`, `ms-ia-fraude` (+ `space-selector-ui`,
`g1-portal-ui`, `admin-ui`).

## G2 — Veille sanitaire & Citoyens

*À compléter par le groupe 2.* Services : `ms-pharmacy-sentinel`,
`ms-citizen-multilingual` (+ leurs fronts).

## G3 — Health Data Hub

*À compléter par le groupe 3.* Services : `ms-entrepot-omop`, `ms-recherche`,
`ms-ia-complications` (+ `recherche-ui`, `supervision-dashboard`).

---

## G4 — Gouvernance IA, Cybersécurité & DPI

Le groupe G4 couvre quatre domaines qui se complètent : enregistrer les IA de santé
(**S1**), les certifier (**S2**), traiter les incidents de cybersécurité (**S3**) et
tenir le dossier médical du patient (**S4**). S1 → S2 → S3 forment la chaîne de vie
d'une IA médicale ; S4 est le DPI qui alimente et surveille le reste de la plateforme.

### `ms-ai-grc` — S1 · Registre national des IA en santé
**Rôle.** Enregistrer les systèmes d'IA utilisés en santé, les classer par niveau de
risque et suivre les analyses d'impact CNDP.

- Un **chercheur** déclare un système d'IA ; le service contrôle la complétude et
  **propose une classe de risque** à partir du questionnaire.
- Un **agent de l'Agence** valide (ou corrige, avec justification) la classe de risque,
  enregistre les **analyses d'impact** des IA à haut risque avec un **avis CNDP simulé**,
  et suit la conformité des exigences.
- Les déclarations conformes sont **publiées dans un registre consultable** (recherche,
  statistiques). Le service ne stocke **aucune donnée patient**.

Port `8009` · route `/api/v1/ai-grc/**` · Spring Boot + PostgreSQL · rôles `CHERCHEUR`,
`AGENT_AGENCE`. Lu par **S2** (qui n'ouvre un dossier que si l'IA est `REGISTERED`) ;
expose `/stats` au Health Data Hub (G3).

### `ms-certification-dm-ia` — S2 · Certification & registre DM-IA
**Rôle.** Le « permis de conduire » des IA médicales : instruire les dossiers DM-IA,
les évaluer sur jeux de test scellés, enregistrer les décisions du comité et tenir un
registre public des IA certifiées, avec re-certification et suspension.

- Un **chercheur** ouvre un dossier pour une IA déjà enregistrée dans S1 et y dépose
  ses documents.
- L'**Agence** évalue l'IA sur des **jeux de test scellés** — évaluation manuelle, ou
  automatisée en appelant l'endpoint de prédiction du chercheur (avec garde-fous SSRF) —
  puis fige un rapport.
- Le **comité de certification** décide (`CERTIFIED` / `REJECTED`) ; les IA certifiées
  entrent dans un **registre public**, avec un certificat valable **24 mois**.
- **Re-certification** périodique, et **suspension** après un incident grave signalé
  par S3.

Port `8010` · route `/api/v1/certification/**` · Spring Boot + PostgreSQL + MinIO ·
rôles `CHERCHEUR`, `AGENT_AGENCE`, `MEMBRE_COMITE_CERT`. Lit **S1** ; reçoit les
incidents de **S3** et lui renvoie les décisions du comité (outbox transactionnel) ;
expose `/stats` au Hub (G3).

### `ms-macert-soc` — S3 · maCERT / SOC santé
**Rôle.** Guichet national de **déclaration des incidents de cybersécurité en santé**,
SOC mutualisé, et notification de re-certification des IA.

- Déclaration et instruction des incidents de cybersécurité du secteur santé.
- Reçoit des **alertes d'accès anormal** (par ex. depuis le DPI, S4) et d'autres sources.
- Signale à **S2** les incidents graves touchant une IA certifiée (ce qui peut
  déclencher une suspension / re-certification) et reçoit en retour les décisions du
  comité.

Port `8011` · route `/api/v1/macert/**` · Spring Boot + PostgreSQL · **REST uniquement**
(pas de Kafka). Interface : `ms-macert-soc/ui` (React). Consulte les comptes
professionnels de G1 en lecture seule ; expose `/stats` au Hub (G3).

### `ms-mdp-clinique` — S4 · Dossier Médical Partagé (DPI)
**Rôle.** DPI centralisé indexé sur l'**INS**, exposé comme une **façade HL7 FHIR R4**,
couvrant consultations, prescriptions, biologie, documents et consentement.

- Façade FHIR R4 sur un modèle MongoDB : `Encounter`, `Observation`, `Composition`
  (compte rendu), `MedicationRequest`, `AllergyIntolerance`, `DocumentReference` ;
  lectures filtrées par rôle et par patient (`$everything`).
- **Matrice de permissions** par rôle (`MEDECIN`, `RECEPTIONNISTE`, `PATIENT`,
  `PHARMACIEN`, `ANALYSTE_CERT`) ; refus et accès sensibles **journalisés** (`AuditEvent`,
  recherche forensique).
- Dépôt / téléchargement de **fichiers** (MinIO) ; **consentement à la recherche** géré
  par le patient lui-même ; **portail patient** (`portal/`) avec connexion OIDC via G1.
- **Événements Kafka** : *Topic A* — publication du dossier complet (Bundle FHIR) pour
  la recherche (→ G3) ; *Topic B* — sorties hospitalières (← G5) ; *Topic C* —
  dispensations (← G2). Émet des **alertes d'accès anormal** vers S3.

Port `8012` · route `/fhir/v1/mdp/**` · Spring Boot + MongoDB + MinIO. Expose `/stats`
au Hub (G3).

---

## G5 — Interopérabilité & Parcours hospitalier

*À compléter par le groupe 5.* Services : `ms-health-data-exchange`,
`ms-hospital-discharge`, `ms-medical-scribe`.
