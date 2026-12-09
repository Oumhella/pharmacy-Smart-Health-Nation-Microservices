# ATTENDU — résultat attendu pour `bundle_dpi_complet.json`

> Critère d'acceptation des étapes 3 à 8. Aucun `concept_id` n'est figé ici :
> ils seront déterminés à l'**étape 3** (schéma `vocab`). Toute cellule « concept_id »
> vaut donc **« à déterminer étape 3 »**.

## Rappels de périmètre

- Patient fictif unique : **Salma Alaoui**, INS `INS-0000000001` (`urn:ma:ins`).
- Régions ciblées par ce bundle : **`region_rabat`** et **`region_tanger`**.
  `region_fes` **n'est pas concernée** (aucune consultation dans une structure de Fès).
- `person` est créé **dans chaque région concernée**, avec **le même `person_id`**
  (étape 7 : id déterministe). Ici : 1 ligne `person` dans `region_rabat`, 1 dans
  `region_tanger`.

### Établissements et routage (règles **provisoires**, à comparer avec le DPI plus tard)

| Identifiant | Présent dans `etablissements.csv` ? | Région attendue | Règle |
|---|---|---|---|
| `CHU-RAB-01` | oui | `region_rabat` | correspondance exacte |
| `HOP-TNG-01` | oui | `region_tanger` | correspondance exacte |
| `PHARM-TET-012` | non | `region_tanger` | (a) code ville `TET` → `region_tanger` |
| `HOP-INCONNU-99` | non | — (anomalie, message NON rejeté) | (a) ville `INCONNU` inconnue |

Règles **provisoires, à comparer avec le DPI plus tard** :
- **(a)** routage d'un établissement : identifiant exact dans `etablissements.csv`,
  sinon code ville de l'identifiant de forme `{TYPE}-{VILLE}-{NUM}`
  (`TET`→`region_tanger`, `TNG`→`region_tanger`, `FES`→`region_fes`, `RAB`→`region_rabat`),
  sinon ligne dans `admin.anomalies` **sans rejeter le message**.
  Donc `PHARM-TET-012` → `region_tanger`, `HOP-INCONNU-99` → anomalie.
- **(b)** `MedicationDispense` sans `Encounter` : région déduite de la prescription liée
  (`authorizingPrescription`). Ici `disp-pres108-01` → `pres-108` → `region_rabat`.
  ⚠️ Tension connue avec (a) : le `performer` de la dispensation est `PHARM-TET-012`
  (→ `region_tanger` selon (a)). La règle (b) prime ici ; **à confirmer avec le DPI**.
- **(c)** Condition chronique sans `Encounter` : toutes les régions où le patient a une
  consultation. Ici `cond-pat001-01` → `region_rabat` **et** `region_tanger`.
- **(d)** un diagnostic de visite (`encounter-diagnosis`) n'a pas de date propre : sa date
  de début est celle de l'`Encounter`. Ici `dx-cons042-01` → début = `2026-01-10T09:00+01:00`.
- **(e)** pas de date de fin de médicament dans le DPI :
  `drug_exposure_end_date` = début + durée (`expectedSupplyDuration` ou `daysSupply`),
  vide si inconnue. Ici `disp-pres108-01` : `daysSupply = 30` → fin = début + 30 j.
- **(f)** `quantity` n'est renseignée que pour les `MedicationDispense`.
  Ici `disp-pres108-01` : `quantity = 90`.
- **(g)** `quantity` et `daysSupply` sont des **objets** `{ value, unit }` : extraire le champ
  **`.value`** (nombre) avant insertion (`quantity.value = 90`, `daysSupply.value = 30`).
- **(h)** `gender` inconnu ou absent → `gender_concept_id = 0`.
- **(i)** `tranche_age` est **dérivée de `birthDate`** à l'ingestion ; `'inconnu'` si `birthDate`
  est absente.
- **(j)** la tension artérielle reste **une seule** `valueString` dans le Bundle (`85354-9`) ;
  elle est **scindée à la conversion** en systolique (`8480-6`) + diastolique (`8462-4`).

## Attendu par région

### `region_rabat`

| Table | Nb lignes | Détail (source) | concept_id |
|---|---|---|---|
| `person` | 1 | `pat-001` | sexe/année : à déterminer étape 3 |
| `care_site` | 1 | `CHU-RAB-01` | à déterminer étape 3 |
| `visit_occurrence` | 1 | `cons-042` (AMB) | `visit_concept_id` = 9202 (AMB) |
| `condition_occurrence` | 2 | `cond-pat001-01` (chronique, codée CIM-10) + `dx-cons042-01` (dx de visite, SNOMED) | à déterminer étape 3 |
| `measurement` | 2 | `obs-cons042-02` « 140/90 mmHg » → **2 lignes** : systolique (`8480-6`, mmHg) + diastolique (`8462-4`, mmHg) | à déterminer étape 3 |
| `drug_exposure` | 2 | `pres-108` (prescrit, ATC `A10BA02`) + `disp-pres108-01` (délivré, ATC `A10BB12`, quantity=90) | à déterminer étape 3 |
| `procedure_occurrence` | 1 | `proc-cons042-01` (SNOMED `430193006`) | à déterminer étape 3 |

### `region_tanger`

| Table | Nb lignes | Détail (source) | concept_id |
|---|---|---|---|
| `person` | 1 | `pat-001` (même `person_id` que Rabat) | à déterminer étape 3 |
| `care_site` | 1 | `HOP-TNG-01` | à déterminer étape 3 |
| `visit_occurrence` | 2 | `cons-043` (IMP → `visit_concept_id` = 9201) + `cons-044` (EMER → `9203`) | 9201 / 9203 |
| `condition_occurrence` | 1 | `cond-pat001-01` (chronique, reportée — règle (c)) | à déterminer étape 3 |
| `measurement` | 2 | `obs-cons042-01` (`8867-4`, `valueQuantity=78`) + `obs-cons042-03` (`valueString` libre) | à déterminer étape 3 |
| `drug_exposure` | 0 | — | — |
| `procedure_occurrence` | 0 | — | — |

### `region_fes`

| Table | Nb lignes |
|---|---|
| toutes | **0** (patient sans consultation à Fès) |

## Ressources écartées (ignorées **et comptées**)

| Type | Nb | Motif |
|---|---|---|
| `AllergyIntolerance` | 1 | hors modèle cible |
| `Composition` | 1 | contient du texte libre (`section.text`) → ignorée |
| `DocumentReference` | 1 | document non ingéré |
| `DiagnosticReport` | 1 | ne contient que des références vers des `Observation` déjà converties |

Total écarté : **4**.

## Anomalies (`admin.anomalies`)

| Type ressource | Id FHIR | Établissement | Motif | Région(s) non créée(s) |
|---|---|---|---|---|
| `Organization` | `HOP-INCONNU-99` | `HOP-INCONNU-99` | établissement inconnu (ville `INCONNU`) | — |
| `Encounter` | `cons-045` | `HOP-INCONNU-99` | établissement de la ressource inconnu | `visit_occurrence` non créée |

Total : **2 lignes**. Le message n'est **pas rejeté** ; ces 2 ressources sont **comptées**.

## Journal d'ingestion (`admin.journal_ingestion`)

- 1 ligne : `source = 'kafka'` (ou `'http'` pour `POST /ingest/fhir`),
  `pseudonyme` = pseudonyme de l'INS (jamais l'INS),
  `regions = {region_rabat, region_tanger}`,
  `lignes_par_table` = agrégat des tableaux ci-dessus,
  `ressources_ecartees` = `{AllergyIntolerance:1, Composition:1, DocumentReference:1, DiagnosticReport:1}`,
  `statut` = succès (avec ≥1 anomalie de routage).

## Cas d'erreur

| Fichier | Réponse attendue |
|---|---|
| `bundle_illisible.json` | **400** (pas de `resourceType: "Bundle"`) |
| `bundle_sans_patient.json` | **422** (Bundle lisible mais inutilisable : aucun `Patient`) |
