# ms-macert-soc

| Information | Valeur |
| :--- | :--- |
| Service Name | `ms-macert-soc` |
| Groupe | G4 — Gouvernance IA, Cybersécurité & DPI |
| Rôle fonctionnel | Guichet national de déclaration des incidents de cybersécurité en santé, SOC mutualisé et notification de re-certification IA. |
| IP Proxmox | `192.168.1.14` |
| Port | `8011` |
| Route API Gateway | `/api/v1/macert/**` |

G4 : ajoutez ici l'implémentation du service et exposez sa documentation OpenAPI à `/docs`.

| Dossier | Contenu |
| :--- | :--- |
| [`ui/`](ui/README.md) | Front de S3 (React + Vite) : mode réel branché sur S3, ou mode maquette avec données simulées |
| [`../doc/g4-ms-macert-soc-integration.md`](../doc/g4-ms-macert-soc-integration.md) | Document d'intégration v2.4 (contrat de référence) |
| [`supervision/`](supervision/g4-ms-macert-soc-supervision-catalogue.md) | Statistiques exposées au Health Data Hub de G3 (`GET /stats`) : catalogue et exemple JSON |

## Lancer le service en local

Prérequis : JDK 21 et Docker. G1 (`ms-identite-ins`, port 8001) doit tourner pour obtenir des jetons.

```bash
docker compose up -d          # PostgreSQL 16 (base macert_soc, utilisateur macert/macert)
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev   # service sur http://localhost:8011, documentation sur /docs
```

Pour lancer aussi le service dans un conteneur : `docker compose --profile app up -d --build`.
Si le port 5432 est déjà pris par une autre base, utiliser `POSTGRES_HOST_PORT=5433` et
`DB_URL=jdbc:postgresql://localhost:5433/macert_soc`.

Il n'y a pas de Kafka : S3 communique uniquement en REST (contrat, décision D1).
Les tests (`./mvnw test`) utilisent H2 en mémoire et n'ont pas besoin de Docker.
