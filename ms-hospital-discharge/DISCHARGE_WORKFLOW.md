# Contrat partagé du workflow de sortie

Ce document décrit la politique de transition et les contrôles actuels. Les permissions et conditions médicales sont contrôlées par les services ; les contrats G4 réels restent à confirmer. La référence des routes est [API_REFERENCE.md](API_REFERENCE.md).

## Statuts

- `PREPARING` : préparation médicale en cours ; statut initial.
- `WAITING_MEDICAL_VALIDATION` : préparation terminée, en attente de validation médicale.
- `WAITING_DEPARTURE` : sortie médicalement validée, en attente du départ effectif.
- `WAITING_G4_SYNC` : départ confirmé, clôture du séjour chez G4 non confirmée.
- `COMPLETED` : clôture confirmée par l'adaptateur G4 ; terminal. Cette confirmation est fictive en profil local et n'est pas implémentée par l'adaptateur HTTP.
- `CANCELLED` : workflow annulé ; terminal.

## Étapes et facturation

Les quatre étapes sont `REPORT` (compte rendu validé), `PRESCRIPTION` (prescription validée si nécessaire), `MEDICAL_DECISION` (décision médicale de sortie) et `INSTRUCTIONS` (consignes expliquées ou remises). Leurs statuts sont `PENDING`, `COMPLETED` et `NOT_APPLICABLE` ; initialement `PENDING`. Seule `PRESCRIPTION` peut être déclarée `NOT_APPLICABLE` à ce stade, sur décision médicale justifiée ; voir `DISCHARGE_PRESCRIPTION.md`.

Le workflow utilise `NOT_CREATED`, `CREATED` et `FAILED`. La facture P4 utilise séparément `GENERATED` et des tarifs de démonstration ; sa propriété et son contrat restent à confirmer avec G1/P4.

## Transitions autorisées

```mermaid
stateDiagram-v2
    [*] --> PREPARING
    PREPARING --> WAITING_MEDICAL_VALIDATION: P3
    WAITING_MEDICAL_VALIDATION --> PREPARING: P3, à confirmer
    WAITING_MEDICAL_VALIDATION --> WAITING_DEPARTURE: P3
    PREPARING --> CANCELLED: P3, à confirmer
    WAITING_MEDICAL_VALIDATION --> CANCELLED: P3, à confirmer
    WAITING_DEPARTURE --> WAITING_G4_SYNC: P4
    WAITING_DEPARTURE --> COMPLETED: P4, confirmation G4
    WAITING_G4_SYNC --> COMPLETED: P4, confirmation G4
    COMPLETED --> [*]
    CANCELLED --> [*]
```

| Statut actuel | Statuts cibles autorisés | Responsable |
|---|---|---|
| `PREPARING` | `WAITING_MEDICAL_VALIDATION`, `CANCELLED` | P3 |
| `WAITING_MEDICAL_VALIDATION` | `PREPARING`, `WAITING_DEPARTURE`, `CANCELLED` | P3 |
| `WAITING_DEPARTURE` | `WAITING_G4_SYNC`, `COMPLETED` | P4 |
| `WAITING_G4_SYNC` | `COMPLETED` | P4 |
| `COMPLETED` | Aucun | Terminal |
| `CANCELLED` | Aucun | Terminal |

Toutes les autres transitions sont interdites, y compris vers le même statut : une répétition ne constitue pas une nouvelle transition métier et est rejetée par la politique. Les valeurs nulles sont rejetées. La gestion des requêtes répétées et de leur éventuelle idempotence relève des futurs services. Les retours vers `PREPARING` et les annulations sont des propositions à confirmer avec P4. Aucun passage vers `CANCELLED` n'est autorisé après le départ effectif.

## Règles actuelles

**Création.** Un seul workflow par `encounter_id`, conformément à l'unicité SQL ; le service initialise le workflow à `PREPARING`, les quatre étapes à `PENDING` et la facturation à `NOT_CREATED`. Le compte, l'INPE et l'établissement proviennent du JWT G1 ; l'INS et le séjour proviennent de G4. L'accès est provisoirement limité au médecin référencé pour le séjour et à son établissement. Le workflow, les étapes et l'événement `WORKFLOW_CREATED` sont enregistrés dans une transaction d'écriture ; la validation réelle du rollback sur MySQL reste à effectuer.

**Préparation médicale — P3.** Le médecin prépare et vérifie les documents nécessaires, dont les versions officielles sont gérées par G4. Une prescription peut être non nécessaire. La préparation peut être corrigée avant validation.

**Validation médicale — P3.** La validation locale vérifie à nouveau la checklist sous verrou, puis effectue les transitions autorisées et complète la décision médicale. La publication documentaire réelle chez G4 reste non implémentée et bloque la validation hors profil local. Voir `DISCHARGE_MEDICAL_VALIDATION.md`.

**Départ et clôture — P4.** P4 confirme le départ effectif. La facturation ne bloque pas automatiquement la sortie médicale ni le départ. `WAITING_G4_SYNC` concerne uniquement la clôture du séjour après le départ. `COMPLETED` exige un retour positif de l'adaptateur ; celui-ci est fictif localement et la clôture HTTP réelle reste à confirmer avec G4.

## Décisions à confirmer

- Avec P4 : conditions, autorisations et traçabilité du retour en préparation et de l'annulation ; règles administratives et traitement des répétitions ; modalités du passage direct à `COMPLETED`.
- Avec G4 : critères de séjour hospitalier actif, contrats et profils FHIR, enregistrement des documents et confirmation de clôture, gestion des erreurs et réessais. Clarifier le stockage des brouillons médicaux.
- Avec G1 et P4 : rôles et permissions, contexte établissement et contrat de facturation.
