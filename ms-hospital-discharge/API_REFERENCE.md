# Référence des API P3/P4

Référence du code de `ms-hospital-discharge`, distincte de tout contrat G1 ou G4. Les champs complets, types et contraintes structurelles des requêtes/réponses sont exposés par `/v3/api-docs` et `/docs`. Dates : instants ISO 8601 UTC, dates de filtre `YYYY-MM-DD`. Aucune donnée clinique ne doit être placée dans les événements administratifs.

## Identité et autorisations

Hors profil `local`, Bearer JWT G1 vérifié par le resource server (signature/JWKS, `iss`, `aud`, expiration et `nbf`). Les claims utilisateur sont `uid`, `roles`, `etablissements`, `etablissement_actif`, et `inpe` pour le médecin. L'établissement actif doit figurer dans les affectations. Les requêtes P3 exigent `MEDECIN` et l'INPE et l'établissement du dossier ; les requêtes P4 exigent `RECEPTIONNISTE` et l'établissement actif du dossier ou de la facture. Les en-têtes utilisateur ne constituent pas une preuve hors local. Le filtrage des patients P4 exige un séjour connu dans l'établissement ; absence de séjour vérifiable ou INS inconnu donne `403 PATIENT_ACCESS_UNCONFIRMED`. Le profil `local` utilise un filtre d'identité fictive isolé.

## Médecin — `/api/v1/discharge`

| Méthode et chemin | Entrée / résultat |
|---|---|
| `POST /` | `CreateDischargeRequest {encounterId}` ; `201 DischargeDetailsResponse` avec workflow et quatre étapes. Vérifie l'hospitalisation et les droits ; unicité par séjour. |
| `GET /my?page=0&size=20` | Page `DischargeResponse`, tri création décroissante ; taille 1 à 100. |
| `GET /my/summary?page=0&size=20` | Page `{workflow, summary}` ; synthèse de statuts, blocage approfondi non vérifié. |
| `GET /my/tracking` | `query`, `searchBy=all\|name\|ins\|encounter`, `department`, `status=all\|blocked\|<DischargeStatus>`, `from`, `to`, `direction=asc\|desc`, `page`, `size` ; réponse `Tracking` avec `content`, pagination, statistiques et `dpiUnavailable`. Date de création UTC inclusive ; statistiques après les autres filtres mais avant le filtre de statut. Recherche nom/service dépend du DPI. |
| `GET /{id}` | `DischargeDetailsResponse` : `workflow`, `steps`, `administrative` (statut/référence de facture et départ). |
| `GET /{id}/context` | Identité patient minimale et séjour depuis le DPI, après vérification. |
| `GET /{id}/tracking` | Métadonnées administratives : `departureConfirmedAt`, `invoiceStatus`, `invoiceId`. |
| `GET /{id}/checklist` | Prérequis, progression, motifs de blocage et éligibilité à la décision. Une anomalie ou dépendance indisponible peut bloquer la checklist. |
| `GET /{id}/report` ; `PUT /{id}/report` ; `POST /{id}/report/complete` | Lecture, brouillon `DischargeReportRequest` et finalisation `DischargeReportResponse`. |
| `GET /{id}/prescription` ; `PUT /{id}/prescription` ; `POST /{id}/prescription/complete` | Lecture, brouillon `PrescriptionDraftRequest` et finalisation `PrescriptionResponse`. |
| `POST /{id}/prescription/not-applicable` | `{justification, confirmReplacement}` ; justification requise par les règles métier et confirmation du remplacement le cas échéant. |
| `GET /{id}/instructions` ; `PUT /{id}/instructions` ; `POST /{id}/instructions/complete` | Lecture, brouillon `InstructionsDraftRequest` et finalisation `InstructionsResponse`. |
| `POST /{id}/validate` ; `GET /{id}/decision` | `{confirmed:true, observations}` puis lecture `MedicalValidationResponse`. La validation revérifie la checklist sous verrou, complète la décision et passe à `WAITING_DEPARTURE`. |

Les brouillons acceptent des champs incomplets ; leur finalisation applique les règles métier. Les limites et champs complets figurent dans les schémas OpenAPI et les documents spécialisés [compte rendu](DISCHARGE_REPORT.md), [ordonnance](DISCHARGE_PRESCRIPTION.md), [consignes](DISCHARGE_INSTRUCTIONS.md), [checklist](DISCHARGE_CHECKLIST.md) et [validation](DISCHARGE_MEDICAL_VALIDATION.md). Le stockage des contenus et la validation ne sont disponibles que localement ; `publishedToG4` reste faux. Aucune version clinique n'est stockée dans `discharge_db`.

## Réception — `/api/reception`

| Méthode et chemin | Entrée / résultat |
|---|---|
| `GET /patients/{ins}` ; `GET /patients/{ins}/encounters` | Patient ou séjours administratifs, limités à l'établissement actif ; données via l'adaptateur DPI. |
| `POST /encounters` | `{patientIns, encounterClass, doctorInpe, motif}` ; `201 EncounterSummaryDto` localement. L'adaptateur HTTP renvoie `501` : création G4 non confirmée. |
| `GET /discharges?status=...` ; `GET /discharges/{id}` | Liste `DischargeSummaryDto` ou détail avec étapes, facture, événements et aperçu Kafka ; `dpiContextAvailable` signale un contexte incomplet. |
| `POST /discharges/{id}/invoice` | Corps facultatif `{additionalItems:[{itemCode,label,category,quantity,unitPrice}]}` ; retourne la facture existante ou la génère après validation médicale. Les lignes doivent être non nulles, avoir une quantité positive, un prix non négatif et des libellés compatibles avec les colonnes ; les montants supérieurs à la capacité de persistance sont refusés. Les tarifs sont fictifs. |
| `GET /discharges/{id}/invoice` ; `GET /invoices` ; `GET /invoices/{invoiceId}` | `InvoiceResponseDto` ou liste. |
| `GET /discharges/{id}/invoice/pdf` ; `GET /invoices/{invoiceId}/pdf` | Facture `application/pdf`. |
| `POST /discharges/{id}/confirm-departure` | `DepartureConfirmationResponse` : départ enregistré et `COMPLETED` si G4 confirme, sinon `WAITING_G4_SYNC` et `g4SyncConfirmed=false`. Une répétition en attente tente à nouveau la synchronisation. |

Le workflow stocke `invoiceStatus=NOT_CREATED\|CREATED\|FAILED`. La facture utilise `GENERATED` ; l'ancien champ P4 `invoiceStatus` traduit `CREATED` en `GENERATED`, et `workflowInvoiceStatus` expose le statut commun. `invoiceId` du workflow est le numéro de facture. `kafkaEventPreview` n'est pas un événement publié.

## Statuts et transitions

Statuts : `PREPARING`, `WAITING_MEDICAL_VALIDATION`, `WAITING_DEPARTURE`, `WAITING_G4_SYNC`, `COMPLETED`, `CANCELLED`. La politique autorise `PREPARING → WAITING_MEDICAL_VALIDATION/CANCELLED`, `WAITING_MEDICAL_VALIDATION → PREPARING/WAITING_DEPARTURE/CANCELLED`, `WAITING_DEPARTURE → WAITING_G4_SYNC/COMPLETED`, `WAITING_G4_SYNC → COMPLETED`. Les deux derniers états sont terminaux. Les transitions permises par la politique ne correspondent pas toutes à un endpoint exposé : aucune route d'annulation ou de retour n'est ici promise. La facturation n'est pas une condition bloquante du départ dans le code actuel. `COMPLETED` nécessite le retour positif de l'adaptateur de clôture ; localement ce retour est simulé, et l'adaptateur HTTP retourne actuellement `false`.

Étapes : `REPORT`, `PRESCRIPTION`, `INSTRUCTIONS`, `MEDICAL_DECISION`, initialement `PENDING` ; elles deviennent `COMPLETED`, ou `NOT_APPLICABLE` uniquement pour une prescription justifiée. Le statut `WAITING_G4_SYNC` concerne la clôture du séjour après départ, pas une publication documentaire.

## Erreurs

Selon l'opération : `400` validation ou données incomplètes ; `401` authentification absente/invalide ; `403` rôle, établissement ou accès refusé ; `404` dossier, étape ou facture absent ; `409` conflit de création, état verrouillé ou validation ; `422` conditions de séjour/facturation/départ non remplies ; `501` création G4 non implémentée ; `502` réponse G4 invalide ; `503` DPI ou stockage indisponible ; `500` erreur interne. Les exceptions métier P4 `ApiException` renvoient `{timestamp,status,code,message}` ; d'autres erreurs métier utilisent `ProblemDetail` avec `code` et éventuellement `errors`. Le format des réponses Spring Security n'est pas garanti identique. Une erreur de communication à la clôture est représentée par la réponse de départ en attente de synchronisation, et non par une clôture réussie.

## Dépendances et décisions ouvertes

- **G1** : les noms de claims et le choix `etablissement_id` sont présents dans `ms-identite-ins` ; configurer et valider les URL, certificats, client OAuth, redirections, audience et routage avec G1. Confirmer délégations, remplacement et droits sur les patients, ainsi que le parcours Bearer de la réception et des PDF.
- **G4** : confirmer recherche patient/séjour, identifiants et autorisations, contenu clinique, lecture/écriture des brouillons, publication et accusé, clôture, idempotence, erreurs et reprise. Les routes HTTP administratives historiques sont des hypothèses ; `findEncounterById` retourne vide sans prouver l'absence du séjour. L'adaptateur HTTP ne confirme pas la clôture. Les mocks et l'adaptateur local ne constituent pas des contrats réels.
- **G1/P4** : confirmer propriété des factures, schéma/migrations, tarifs, idempotence et contrats de facturation. Les tables P4 sont absentes du SQL officiel ; la proposition locale séparée n'est pas une migration approuvée.
- **MySQL** : valider en environnement dédié les mappings, enums, dates, contraintes et verrouillages ; H2 ne démontre pas leur compatibilité. Voir [MYSQL_G4_INTEGRATION.md](MYSQL_G4_INTEGRATION.md).
