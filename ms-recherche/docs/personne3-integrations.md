# Personne 3 — intégrations et contrats API

Ce document décrit les pages Personne 3, les routes attendues et les dépendances
encore manquantes. En mode démo (`VITE_USE_MOCKS=true`), Cohortes, Extraction et
Registres utilisent des données synthétiques depuis `recherche-ui/src/api/cohortesMock.ts`.
Avec `VITE_USE_MOCKS=false`, ces pages appellent l'API réelle.
Pour l'essai en mode démo, utilisez l'identifiant de projet `4` pour les
statistiques et l'extraction (`PERSON` ou `VISIT`). Les registres de démo
acceptent `http://snomed.info/sct|44054006`, `http://snomed.info/sct|59621000`
et `http://snomed.info/sct|195967001`.

## Frontend

Le Frontend appelle les API relatives sous `/api/v1/recherche`; il conserve la
configuration `VITE_API_BASE_URL` et le proxy de développement existants.
`api/cohortes.ts` contient les appels et les contrats TypeScript consommés par
les pages Cohortes, Extraction et Registres.

Les pages affichent explicitement les erreurs HTTP. Comme `GET /projects`
n'existe pas encore, le chercheur saisit l'identifiant du projet; l'API vérifie
son existence, son propriétaire et son statut avant tout accès. Cette saisie
ne remplace jamais l'autorisation serveur.

## Routes attendues

| Méthode et route | Accès | État |
| --- | --- | --- |
| `GET /api/v1/recherche/projects` | Chercheur | Dépend de l'API Projets (Personne 1), actuellement non implémentée; non appelée par les pages Personne 3 |
| `GET /api/v1/recherche/projects/{id}/cohort/stats` | Chercheur propriétaire du projet accepté | Route présente; répond `503 DEPENDENCY_UNAVAILABLE` tant que l'Entrepôt n'expose pas de statistiques par cohorte |
| `GET /api/v1/recherche/projects/{id}/extract` | Chercheur propriétaire du projet accepté | Route présente; répond `503 DEPENDENCY_UNAVAILABLE` tant que le contrat d'extraction OMOP n'existe pas |
| `GET /api/v1/recherche/registres/{pathologie}` | Chercheur | Route présente; répond `503 DEPENDENCY_UNAVAILABLE` tant qu'un registre n'est pas exposé |
| `GET /api/v1/recherche/audit?page=0&size=50` | `COMITE_RECHERCHE` ou `SUPER_ADMIN` | Implémentée; pagination de 1 à 100 éléments et journalisation de la consultation |

Les endpoints indisponibles n'exposent pas de réponses de succès factices.
Les statistiques et extractions vérifient l'identité issue du JWT et masquent
l'existence des projets appartenant à un autre chercheur en répondant `404`.
Un projet doit avoir le statut `ACCEPTE`.

## Contrats de réponse proposés à valider

Les DTOs Java et types TypeScript décrivent la forme attendue par le Frontend :

- Statistiques : `{ projectId, patientCount, byRegion, aggregates, updatedAt }`.
- Extraction : `{ projectId, status, generatedAt, authorizedRecordCount, aggregates, restrictions }`.
- Registre : `{ pathologie, libelle, description, indicators }`.
- Un compte d'effectif `null` signifie qu'il est masqué ou indisponible. Le
  Frontend masque aussi défensivement toute valeur numérique inférieure à 10.

Avant l'intégration de données réelles, les groupes ms-recherche et Entrepôt
doivent valider ces schémas et exposer des données strictement agrégées. Le seul
endpoint OMOP actuellement disponible pour les volumes est `GET /stats`, qui
renvoie des comptes globaux par table et région : il ne permet pas de calculer
une cohorte liée à un projet et n'est donc pas utilisé comme substitut.

## Dépendances à résoudre

1. Personne 1 : implémenter `GET /projects` et confirmer la forme de ses projets
   pour remplacer la saisie manuelle de l'identifiant par une sélection.
2. Entrepôt OMOP : définir et implémenter un endpoint de statistiques d'une
   cohorte fondée sur les critères du projet, avec agrégation régionale et
   masquage serveur des effectifs `< 10`.
3. Entrepôt OMOP / ms-recherche : définir l'extraction autorisée, les colonnes,
   les restrictions et le résultat. Le `GET /projects/{id}/extract` prévu ne
   décrit pas de demande persistante ni de suivi de statut; ce cycle de vie
   reste à spécifier avant d'annoncer une demande d'extraction asynchrone. Le
   Frontend appelle donc le GET comme une consultation et ne prétend pas créer
   une demande durable.
4. Entrepôt OMOP : fournir le contrat et la source des registres de pathologies.
5. Valider si la lecture du journal d'audit doit être paginée différemment ou
   filtrée selon d'autres rôles.

## Lancement et vérification

- Frontend : `cd recherche-ui; npm run build`
- Backend : `mvn test` depuis la racine `ms-recherche`.

La configuration locale conserve `VITE_API_BASE_URL` et `VITE_RECHERCHE_URL`;
aucune URL de gateway n'est codée en dur dans les services Frontend.
