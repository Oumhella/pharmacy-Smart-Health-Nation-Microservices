# Documentation liée du Multilingual Citizen Layer

Cette documentation relie les sources du dépôt utiles au développement de G2 et au chatbot RAG. Elle distingue le code réellement disponible des fonctionnalités décrites comme cible.

## Sources principales

- [Spécification du Citizen Layer](../ms-citizen-multilingual.md)
- [Conception des deux microservices G2](../Conception_microservices_G2.md)
- [README Pharmacy Sentinel](../../ms-pharmacy-sentinel/README.md)
- [README API Gateway](../../api-gateway/README.md)
- [README racine](../../README.md)

## Documents RAG

- [Catalogue des endpoints](rag/source-catalog.md)
- [Capacités du portail](rag/site-capabilities.md)
- [Périmètre du chatbot](rag/chatbot-scope.md)
- [Manifest des sources](rag/knowledge-manifest.json)
- [Contrat OpenAPI](openapi.yaml)

## Authentification G1

Le frontend d'authentification est fourni par G1. Ce microservice ne collecte
aucun mot de passe et ne gère pas l'écran de connexion. Il expose seulement
`GET /api/v1/citizen/auth/config` pour partager le contrat OIDC et
`GET /api/v1/citizen/auth/me` pour vérifier les JWT reçus via le gateway.

Les valeurs par défaut sont alignées sur `ms-identite-ins` : issuer
`http://localhost:8001`, JWKS `http://localhost:8001/oauth2/jwks`, audience
`platform-api` et gateway `http://localhost:8080`. Les rôles sont lus depuis le
claim `roles` et restent contrôlés par chaque service propriétaire.

Une fonctionnalité ne peut être annoncée comme disponible que si elle existe dans le code ou dans un contrat validé. Les éléments proposés ou à développer doivent être présentés comme futurs.

