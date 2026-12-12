# ms-entrepot-omop

Service d'alimentation du **Health Data Hub** (G3). Il reçoit les dossiers cliniques au format **HL7 FHIR R4**, pseudonymise l'identité des patients, convertit les données au modèle **OMOP** et les range dans l'entrepôt PostgreSQL de leur région, après contrôle de qualité.

C'est le **seul service autorisé à écrire dans l'entrepôt**. `ms-recherche` et `ms-ia-complications` le lisent en lecture seule.

> **État :** en développement. Les API et la configuration ci-dessous sont **prévues** et peuvent encore évoluer ; tout changement de contrat sera annoncé aux groupes concernés.

## 1. Rôle

**Ce que fait le service**
- Reçoit les Bundles FHIR R4 **poussés** par le DPI (`ms-mdp-clinique`) sur `POST /api/v1/entrepot/ingest/fhir`.
- Rejette un Bundle qui n'est pas du FHIR R4 valide, et trace le rejet.
- Exclut les patients qui se sont **opposés** à la réutilisation de leurs données (oppositions transmises par `ms-health-data-exchange`).
- **Pseudonymise l'INS dès l'entrée**, avant tout stockage : HMAC-SHA256 avec une clé secrète. Le même INS donne toujours le même pseudonyme (`P-` suivi de 8 caractères hexadécimaux, ex. `P-8F3A2C91`). L'INS n'est jamais stocké ni journalisé.
- Convertit les ressources FHIR au modèle **OMOP**, pour **toutes les pathologies**.
- Détermine la **région** à partir de l'établissement producteur et charge les données dans le schéma de cette région.
- Contrôle la qualité (complétude, cohérence, codage) et **journalise chaque ingestion**.

**Ce qu'il ne fait pas**
- Aucune gestion d'identité, de comptes ni de rôles : c'est `ms-identite-ins` (G1).
- Aucune **fusion d'identités** : les doublons sont résolus par les autres groupes avant l'envoi.
- Aucune conservation de texte libre, d'imagerie ni de données de facturation.
- Aucun accès chercheur : c'est `ms-recherche`.

## 2. Place dans l'architecture

```
ms-mdp-clinique ──POST Bundle FHIR──► api-gateway :8080 ──► ms-entrepot-omop :8006 ──écrit──► PostgreSQL « entrepot »
ms-health-data-exchange ──opposition──►─┘  (vérifie le JWT)    │ (revérifie le JWT)            ├─ region_fes
                                                                │                               ├─ region_rabat
ms-identite-ins :8001 ◄── clés publiques (JWKS) ────────────────┘                               ├─ region_tanger
service-registry :8761 ◄── inscription Eureka ─── ms-entrepot-omop                              ├─ vocab
                                                                                                 └─ admin
                                   ms-recherche, ms-ia-complications ──lecture seule (régions)──┘
```

**Traitement d'un Bundle, dans l'ordre :**
1. Vérifier le jeton (zero-trust) et le format FHIR R4.
2. Lire l'INS, vérifier qu'il n'est pas dans la liste des oppositions.
3. Calculer le pseudonyme.
4. Trouver la région à partir de l'établissement.
5. Convertir en OMOP, en écartant les ressources non conservées.
6. Contrôler la qualité et insérer dans le schéma de la région.
7. Écrire la ligne du journal d'ingestion.

## 3. Stack technique

|                     |                                                     |
| ------------------- | --------------------------------------------------- |
| Langage / framework | Python 3.12, FastAPI                                |
| Base de données     | PostgreSQL 16                                       |
| Exécution locale    | Docker Compose (PostgreSQL + service)               |
| Inscription         | Eureka (`py-eureka-client`), nom `ms-entrepot-omop` |
| Vérification JWT    | Bibliothèque JOSE (RS256, JWKS)                     |
| Données de test     | Synthea (~1 000 patients FHIR R4), adaptés au Maroc |
| Documentation API   | OpenAPI / Swagger sur `/docs`                       |

## 4. Données

### 4.1 Ce qu'on garde et ce qu'on jette

| On garde (toutes pathologies)                                                                   | On ne garde jamais                                           |
| ----------------------------------------------------------------------------------------------- | ------------------------------------------------------------ |
| `Patient` : pseudonyme, sexe, **année** de naissance                                            | Nom, adresse, téléphone, CNIE, INS, date de naissance exacte |
| `Encounter`, `Condition`, `Observation`, `MedicationRequest`, `MedicationDispense`, `Procedure` | Texte libre : notes, comptes rendus, `DocumentReference`     |
| Résultats structurés des `DiagnosticReport`                                                     | Facturation : `Claim`, `ExplanationOfBenefit`, `Coverage`    |
|                                                                                                 | Imagerie DICOM                                               |

Les ressources non conservées sont ignorées et comptées dans le journal d'ingestion.

### 4.2 Organisation de la base `entrepot`

| Schéma                                        | Contenu                                                                                            | Accès                                                                        |
| --------------------------------------------- | -------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------- |
| `region_fes`, `region_rabat`, `region_tanger` | Entrepôt OMOP, mêmes tables dans chaque région (12 régions à terme)                                | Écriture : ce service. Lecture seule : `ms-recherche`, `ms-ia-complications` |
| `vocab`                                       | Vocabulaires OMOP officiels (OHDSI Athena) : `concept`, `concept_relationship`, `concept_ancestor` | Lecture seule pour tous                                                      |
| `admin`                                       | Fonctionnement du service                                                                          | Ce service uniquement                                                        |

### 4.3 Tables de l'entrepôt (dans chaque schéma régional)

| Table                                             | Source FHIR                                    | Attributs principaux                                                                                                                                                                                                          |
| ------------------------------------------------- | ---------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `person`                                          | `Patient`                                      | `person_id` (calculé à partir du pseudonyme, identique dans toutes les régions), `person_source_value` (pseudonyme), `gender_concept_id` (`8507` homme, `8532` femme), `year_of_birth`                                        |
| `care_site`                                       | référentiel des établissements                 | `care_site_id`, `care_site_source_value` (ex. `CHU-FES-01`), `care_site_name`                                                                                                                                                 |
| `visit_occurrence`                                | `Encounter`                                    | `visit_occurrence_id`, `person_id`, `visit_concept_id`, `visit_start_date`, `visit_end_date`, `care_site_id`                                                                                                                  |
| `condition_occurrence`                            | `Condition`                                    | `condition_occurrence_id`, `person_id`, `visit_occurrence_id`, `condition_concept_id`, `condition_start_date`, `condition_end_date`, `condition_source_value`                                                                 |
| `measurement`                                     | `Observation`, résultats de `DiagnosticReport` | `measurement_id`, `person_id`, `visit_occurrence_id`, `measurement_concept_id`, `measurement_date`, `value_as_number`, `unit_source_value`, `range_low`, `range_high`, `measurement_source_value`                             |
| `drug_exposure`                                   | `MedicationRequest`, `MedicationDispense`      | `drug_exposure_id`, `person_id`, `visit_occurrence_id`, `drug_concept_id`, `drug_exposure_start_date`, `drug_exposure_end_date`, `drug_type_concept_id` (prescrit ou délivré), `quantity`, `days_supply`, `drug_source_value` |
| `procedure_occurrence`  | `Procedure`                                    | `procedure_occurrence_id`, `person_id`, `visit_occurrence_id`, `procedure_concept_id`, `procedure_date`, `procedure_source_value`                                                                                             |

**Codes :** les codes reçus (SNOMED, LOINC, RxNorm, CIM-10, ATC) sont traduits en concepts OMOP standards grâce au schéma `vocab`. Le code d'origine est toujours conservé dans `*_source_value`. Un code sans équivalent est gardé avec `concept_id = 0`. Les rares codes marocains locaux passent par une petite table de correspondance (`source_to_concept_map`).

### 4.4 Tables du schéma `admin`

| Table               | Attributs                                                                                                                            | Sert à                                                                                                                 |
| ------------------- | ------------------------------------------------------------------------------------------------------------------------------------ | ---------------------------------------------------------------------------------------------------------------------- |
| `journal_ingestion` | `id`, `recu_le`, `client_sub`, `region`, `statut` (`accepte`, `rejete`, `exclu`), `nb_recues`, `nb_gardees`, `nb_ecartees`, `erreur` | Savoir qui a envoyé quoi, quand, et ce qu'on en a fait                                                                 |
| `opposition`        | `pseudonyme`, `date_opposition`, `source`                                                                                            | Exclure les patients opposés. Copie locale tenue à jour par les messages de G5, avec une resynchronisation quotidienne |
| `rapport_qualite`   | `id`, `date`, `region`, `table_cible`, `regle`, `nb_lignes`, `nb_anomalies`, `bloquant`                                              | `GET /quality/reports`                                                                                                 |

## 5. Configuration

| Variable d'environnement | Valeur par défaut                                        | Description                                                                 |
| ------------------------ | -------------------------------------------------------- | --------------------------------------------------------------------------- |
| `SERVER_PORT`            | `8006`                                                   | Port HTTP                                                                   |
| `DATABASE_URL`           | `postgresql://entrepot:entrepot@localhost:5432/entrepot` | Connexion PostgreSQL (valeur de développement local uniquement)             |
| `PSEUDONYM_KEY`          | *(aucune)*                                               | Clé secrète HMAC. **Obligatoire** : le service refuse de démarrer sans elle |
| `INS_IDENTIFIER_SYSTEM`  | *(à fixer avec G1)*                                      | `system` de l'identifiant `Patient` qui porte l'INS                         |
| `ETABLISSEMENTS_CSV`     | `./data/etablissements.csv`                              | Référentiel `etablissement_id,nom,region`                                   |
| `IDENTITY_ISSUER`        | `http://localhost:8001`                                  | `iss` attendu dans les jetons                                               |
| `IDENTITY_JWK_SET_URI`   | `http://localhost:8001/oauth2/jwks`                      | Clés publiques de `ms-identite-ins` (URL directe)                           |
| `JWT_AUDIENCE`           | `platform-api`                                           | `aud` attendu                                                               |
| `ROLES_CLAIM`            | *(à fixer avec G1)*                                      | Nom du claim qui porte les rôles                                            |
| `INGEST_SCOPE`           | *(à fixer avec G1)*                                      | Scope requis pour appeler `/ingest/fhir`, ex. `entrepot.ingest`             |
| `EUREKA_URL`             | `http://localhost:8761/eureka/`                          | Serveur Eureka                                                              |

Le vrai fichier `.env` n'est jamais poussé sur GitHub ; seul `.env.example` l'est.

## 6. Lancement en local (prévu)

```bash
cd ms-entrepot-omop
cp .env.example .env        # puis renseigner PSEUDONYM_KEY
docker compose up -d --build
# Swagger : http://localhost:8006/docs
```

Les vocabulaires OMOP (zip Athena) sont téléchargés une fois par chaque développeur et chargés au démarrage. Ils ne sont pas dans git (taille et licence).

## 7. Endpoints

Tous les endpoints sont servis **sous le préfixe `/api/v1/entrepot`**, car la gateway transmet les chemins sans les modifier. Tous exigent un JWT valide.

| Méthode et route                          | Appelant       | Autorisation      | Rôle                                                            |
| ----------------------------------------- | -------------- | ----------------- | --------------------------------------------------------------- |
| `POST /api/v1/entrepot/ingest/fhir`       | DPI (G4)       | scope d'ingestion | Recevoir un Bundle FHIR R4 (un patient par Bundle)              |
| `POST /api/v1/entrepot/events/opposition` | G5             | client G5         | Enregistrer une opposition (provisoire, en attendant un broker) |
| `GET /api/v1/entrepot/quality/reports`    | administrateur | rôle `admin`      | Derniers rapports de qualité                                    |
| `GET /api/v1/entrepot/stats`              | administrateur | rôle `admin`      | Volumes par région et par table                                 |
| `GET /docs`                               | développeurs   | —                 | Documentation OpenAPI                                           |

**Réponses de `POST /ingest/fhir`**

> ⚠️ **Changement de contrat HTTP ** — à communiquer 
> consommateur de l'API : le succès renvoie désormais **`200`** (et non `201`) avec le
> nouveau format ci-dessous ; les rejets utilisent `400` / `422` ; une erreur interne
> renvoie `500`. Les codes `401` / `403` (sécurité JWT) sont inchangés.

Corps de réponse en cas de succès (`200`) :

```json
{
  "statut": "accepte",
  "regions": ["region_fes"],
  "inseres":  {"region_fes": {"person": 1, "visit_occurrence": 2}},
  "supprimes": {"region_fes": {"person": 0}},
  "nb_anomalies": 3
}
```

| Code  | Cas                                                                                                                                                                                                                                             |
| ----- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `200` | Bundle traité. `"statut": "accepte"` : données écrites (voir le format ci-dessus). `"statut": "sans_region"` : aucune région n'a pu être déterminée depuis le référentiel → `regions: []`, aucune écriture ; **ce n'est pas une ingestion réussie**, c'est un trou de référentiel signalé explicitement. |
| `400` | Bundle **illisible** (pas un FHIR R4 exploitable).                                                                                                                                                                                              |
| `401` | Jeton absent ou invalide.                                                                                                                                                                                                                       |
| `403` | Jeton valide, mais scope d'ingestion (`INGEST_SCOPE`) absent.                                                                                                                                                                                    |
| `422` | Bundle **inutilisable** (structure FHIR lisible mais inexploitable : entrées invalides, etc.).                                                                                                                                                  |
| `500` | Erreur interne (écriture OMOP, journal d'ingestion, erreur de programmation). Réponse **générique**, sans aucune donnée sensible (ni INS, ni pseudonyme, ni contenu médical).                                                                    |

Les réponses d'erreur (`400`, `422`, `500`) ont la forme générique `{"detail": "..."}` et n'exposent **jamais** de donnée patient ni d'identifiant interne. Un JSON syntaxiquement invalide est rejeté directement par FastAPI (`422`).

Le contrat détaillé sera publié dans `doc/payloads/g3-ms-entrepot-omop.json`.

## 8. Sécurité

- **Zero-trust :** comme le demandent les README de la gateway et de `ms-identite-ins`, le service **revérifie lui-même chaque JWT** : signature RS256 avec les clés du JWKS (mises en cache, rechargées quand un `kid` est inconnu), `iss`, `aud`, `exp`, `nbf`.
- **Rôles et scopes :** lus dans le jeton, **gérés uniquement par G1**. Aucune correspondance locale.
- **Pseudonymisation :** irréversible sans la clé ; la clé n'est jamais dans le code ni dans git.
- **Aucune donnée nominative** dans l'entrepôt, les journaux ou les réponses.
- **Accès PostgreSQL :** un rôle d'écriture pour ce service ; un rôle en lecture seule (`entrepot_readonly`), limité aux schémas régionaux (`region_fes`, `region_rabat`, `region_tanger`) et à `vocab`, pour `ms-recherche` et `ms-ia-complications`.

### 8.1 Rôle PostgreSQL en lecture seule (`ms-recherche`, `ms-ia-complications`)

Le script idempotent `db/02_roles_readonly.sql` crée le rôle `entrepot_readonly` et applique les droits minimaux :
- `CONNECT` sur la base, `USAGE` et `SELECT` (tables actuelles et futures) sur `region_fes`, `region_rabat`, `region_tanger` (et `vocab` s'il existe).
- Aucun droit d'écriture (`INSERT`, `UPDATE`, `DELETE`) et révocation explicite de tout accès à `admin` (ainsi que `analytics` et `dwh` s'ils existent).

Dans le Compose racine, `db/02_roles_readonly.sql` s'exécute après la création des schémas régionaux et de `dwh`/`admin`. Le mot de passe initial vient de `DATA_HUB_READONLY_PASSWORD` dans le `.env` racine (valeur d'exemple seulement dans `.env.example`). Sur une base déjà initialisée, exécuter le script manuellement :
```bash
docker compose exec -T data-hub-postgres psql -U hdh -d hdh \
  -v ON_ERROR_STOP=1 -f /docker-entrypoint-initdb.d/02_roles_readonly.sql
# Côté ms-recherche / ms-ia-complications :
# DATABASE_URL=postgresql://entrepot_readonly:<mot_de_passe>@data-hub-postgres:5432/hdh
```
Si `vocab` ou un schéma protégé comme `analytics` est créé ultérieurement, relancer le script pour appliquer les droits. Les scripts d'initialisation Compose ne sont pas rejoués sur un volume PostgreSQL déjà initialisé.

## 9. Ce dont nous avons besoin des autres groupes

### G1 — `ms-identite-ins` et `api-gateway`
- Un **claim de rôles** dans les jetons : nom et valeurs (`chercheur`, `comite`, `admin`, `medecin`), sous forme de liste. Les jetons actuels n'en contiennent pas.
- Un moyen d'autoriser un **service** appelant avec `client_credentials` (donc sans rôle) : par exemple un scope `entrepot.ingest` pour le client du DPI.
- Le **format de l'INS** dans FHIR : `system` et format de la valeur.
- La confirmation que l'issuer reste `http://localhost:8001` et que le JWKS est joignable depuis nos conteneurs.
- La confirmation que les doublons d'identité sont résolus **avant** l'envoi des dossiers.

### G4 — `ms-mdp-clinique` (dossier médical)
- **Envoi** des Bundles FHIR R4 vers `POST /api/v1/entrepot/ingest/fhir`, via la gateway, avec un jeton `client_credentials`. Un Bundle par patient ; fréquence à convenir.
- **`Patient`** : identifiant INS, `gender`, `birthDate`.
- **Établissement producteur** : `serviceProvider` (Encounter) ou `custodian`, avec un identifiant du référentiel commun (ex. `CHU-FES-01`).
- **Codes** : diagnostics en SNOMED ou CIM-10, analyses en LOINC avec unité UCUM, médicaments en RxNorm, ATC ou code national, actes en SNOMED.

### G2 — `ms-pharmacy-sentinel` (pharmacie)
- Pas d'échange direct. Les dispensations nous arrivent par le DPI, sous forme de `MedicationDispense`. Nous avons besoin qu'elles contiennent le **code du médicament**, la **date**, la **quantité** et le **lien vers la prescription** (`authorizingPrescription`).
- Les ventes agrégées par province sont **optionnelles** et ne sont pas nécessaires pour démarrer.

### G5 — `ms-health-data-exchange` (consentements)
- Le **message d'opposition** : nom, contenu (INS du patient, date) et confirmation que G5 en est la seule source.
- Un moyen de récupérer **la liste complète des oppositions**, pour la resynchronisation quotidienne.

## 10. Tests prévus

| Test             | Vérifie                                                                                                 |
| ---------------- | ------------------------------------------------------------------------------------------------------- |
| Pseudonymisation | Même INS → même pseudonyme ; clé différente → pseudonyme différent ; aucune donnée nominative en sortie |
| Routage          | Établissement connu → bon schéma ; établissement inconnu → `422`                                        |
| Conversion       | Un Bundle d'exemple produit les bonnes lignes dans les bonnes tables, avec les bons concepts OMOP       |
| Opposition       | Un patient opposé n'est pas chargé, et ses données déjà chargées sont retirées                          |
| Sécurité         | Jeton absent, expiré, mauvais `iss` ou mauvais `aud` → `401` ; client non autorisé → `403`              |
| Qualité          | Un défaut volontairement introduit apparaît dans `GET /quality/reports`                                 |

## 11. Points ouverts

| Sujet                                                                            | Avec      |
| -------------------------------------------------------------------------------- | --------- |
| Nom et valeurs du claim de rôles ; autorisation des clients de service           | G1        |
| Format de l'INS                                                                  | G1        |
| Fréquence et mode d'envoi des Bundles                                            | G4        |
| Contenu des `MedicationDispense`                                                 | G2, G4    |
| Nom et format du message d'opposition ; liste complète pour la resynchronisation | G5        |
| Ajout de `procedure_occurrence` (6e table)                                       | équipe G3 |

## 12. Initialisation de la supervision sur une base existante

Les scripts montés dans `/docker-entrypoint-initdb.d/` ne s'exécutent qu'au premier démarrage sur un volume PostgreSQL vide. Pour appliquer la structure de supervision (`dwh`, `admin`, rôle `collecte_hdh`) sur une base déjà initialisée :

```bash
docker compose exec data-hub-postgres sh /docker-entrypoint-initdb.d/01_supervision_dwh.sh
```
