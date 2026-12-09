# `data/samples/dpi/` — jeux de test du contrat DPI

> **Données fictives, forme calquée sur le contrat DPI du 2026-12-05.**
> Aucune donnée réelle, aucun secret. Toute ressemblance avec des personnes
> réelles serait fortuite.

Rôle de chaque fichier :

| Fichier | Rôle |
|---|---|
| `bundle_dpi_complet.json` | Bundle FHIR R4 `type: "collection"` = dossier COMPLET d'un patient consentant (républication à chaque changement). Sert de base aux étapes 3 à 8. Nombreux champs nominatifs/textuels présents **volontairement** pour vérifier qu'ils sont ignorés. |
| `bundle_illisible.json` | Objet JSON **sans** `resourceType: "Bundle"` → doit donner **HTTP 400**. |
| `bundle_sans_patient.json` | Bundle lisible mais **sans `Patient`** → doit donner **HTTP 422**. |
| `ATTENDU.md` | Résultat attendu table par table et région par région (critère d'acceptation). |
| `README.md` | Ce fichier. |

Points de contrat couverts par `bundle_dpi_complet.json` :
- clé de message = INS (`Patient.identifier.system = "urn:ma:ins"`), **jamais stockée** ;
- 2 établissements hospitaliers dans **2 régions** (`CHU-RAB-01`, `HOP-TNG-01`) + 3 `Encounter`
  (classes `AMB`/`IMP`/`EMER`) → **un patient peut concerner plusieurs régions** ;
- `Encounter.participant.individual` avec champs **non FHIR** (`nom`, `prenom`, `specialite`) ;
- Condition chronique `problem-list-item` **sans** `encounter` + `encounter-diagnosis` **avec**
  `encounter` ; codage CIM-10 (`http://hl7.org/fhir/sid/icd-10`) et SNOMED ;
- Observations : `8867-4` (`valueQuantity`), `85354-9` avec `valueString "140/90 mmHg"`
  (à découper en systolique/diastolique), et une `valueString` libre ;
- `Procedure` SNOMED ; `MedicationRequest` ATC ; `MedicationDispense` avec
  `medicationCodeableConcept` **différent** de la prescription + `authorizingPrescription`
  + `performer` → `Organization/PHARM-TET-012` **absente** des `entry` ;
- ressources à ignorer : `AllergyIntolerance`, `Composition` (avec `section.text`),
  `DocumentReference`, `DiagnosticReport` (références vers des `Observation` seulement) ;
- 1 ressource rattachée à un établissement **inconnu** (`HOP-INCONNU-99`).
