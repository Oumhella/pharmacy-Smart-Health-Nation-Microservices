# Contrat Citizen Layer → Pharmacy Sentinel

## Principe

Le formulaire citoyen appelle uniquement :

```text
POST /api/v1/citizen/pharmacy-integration-requests
```

Le Citizen Layer valide le payload, le conserve dans `pharmacy_integration_requests`
et le transmet à Sentinel par un appel serveur-à-serveur. Le navigateur ne contacte
jamais Sentinel ni G1. La demande ne crée pas immédiatement une officine et ne
crée aucun compte d'identité : la validation finale appartient à l'administration
de `ms-pharmacy-sentinel`.

## Référentiels

```text
GET /api/v1/citizen/pharmacy-integration-requests/referentials
```

Le catalogue actuel est explicitement une démonstration. Il devra être remplacé
par le référentiel officiel exposé par Sentinel avant la mise en production.

## Payload transmis à Sentinel

```json
{
  "externalRequestId": "7b9c1b55-1a78-4e0a-a1ee-fd0f9a332001",
  "formLanguage": "fr",
  "applicant": {
    "nom": "Exemple",
    "prenom": "Nadia",
    "email": "nadia@example.ma",
    "telephone": "+212600000000",
    "qualite": "PHARMACIEN_RESPONSABLE"
  },
  "pharmacy": {
    "name": "Pharmacie Exemple",
    "address": "12 rue Exemple",
    "regionCode": "RABAT_SALE_KENITRA",
    "provinceCode": "RABAT",
    "communeCode": "RABAT",
    "phone": "+212500000000",
    "latitude": 34.02,
    "longitude": -6.84,
    "authorizationNumber": null
  },
  "responsiblePharmacist": {
    "nom": "Exemple",
    "prenom": "Nadia",
    "cin": "AB123456",
    "email": "nadia@example.ma",
    "telephone": "+212600000000"
  },
  "documents": [],
  "consent": true
}
```

## Endpoint attendu côté Sentinel

Sentinel expose un endpoint serveur-à-serveur avec authentification technique :

```text
POST /api/v1/sentinel/pharmacy-integration-requests
```

Dans le Compose local partagé, le Citizen Layer appelle le conteneur Sentinel
directement sur le réseau Docker interne (`http://ms-pharmacy-sentinel:8004`).
Le secret `PHARMACY_INTEGRATION_API_TOKEN` est injecté dans les deux services.
La gateway existante exige un JWT G1 sur les routes métier et ne doit pas
recevoir ce bearer opaque.

Le Citizen Layer envoie l'en-tête `Idempotency-Key` égal à
`externalRequestId` et `Authorization: Bearer ...`, avec le secret configuré
côté serveur par `PHARMACY_SENTINEL_API_TOKEN`. Sentinel doit répondre `202` avec
un identifiant de suivi :

```json
{
  "requestId": "sentinel-request-123",
  "status": "PENDING_REVIEW"
}
```

Un replay du même `externalRequestId` et du même payload doit répondre `202`
avec le même identifiant. Un identifiant réutilisé avec un payload différent
répond `409`; ce n'est pas un succès. Une indisponibilité de Sentinel conserve la demande avec le
statut `RETRY_REQUIRED` au lieu de perdre la demande ou d'afficher une erreur
interne au citoyen.

## Statuts Citizen Layer

| Statut | Signification |
| --- | --- |
| `RECEIVED` | Demande conservée ; Sentinel n'est pas encore configuré |
| `PENDING_SENTINEL_REVIEW` | Demande transmise, en attente de validation administrative |
| `RETRY_REQUIRED` | Demande conservée, transmission à réessayer |

Les champs de numéro et justificatif d'autorisation sont acceptés par le Citizen
Layer, mais leur traitement métier reste à confirmer avec le DTO de Sentinel.
