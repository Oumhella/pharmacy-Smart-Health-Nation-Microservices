# ms-hospital-discharge

Microservice G5 de préparation médicale P3 et de finalisation administrative P4. Java 21, Maven, Spring Boot 3.5 ; port `8014` par défaut. [API_REFERENCE.md](API_REFERENCE.md) décrit les routes, DTO, erreurs, rôles, transitions et dépendances. Swagger UI : `http://localhost:8014/docs` ; OpenAPI JSON : `http://localhost:8014/v3/api-docs`.

Les opérations médicales nécessitent le rôle `MEDECIN`, le même INPE et le même établissement actif que le dossier ; la réception nécessite `RECEPTIONNISTE` et le même établissement actif. Hors profil local, le service valide un JWT G1. La page P4 est accessible, mais son navigateur ne propage pas encore de Bearer ni aux liens PDF : un client/proxy authentifié est nécessaire hors local. Voir [SECURITE_G1.md](SECURITE_G1.md).

## Démarrage H2 local

Dans PowerShell, à partir de la racine du dépôt :

```powershell
cd ms-hospital-discharge
mvn spring-boot:run '-Dspring-boot.run.profiles=local'
```

Le profil `local` utilise H2 en mémoire et `create-drop` : données perdues à l'arrêt. Identités, DPI et documents médicaux sont fictifs ; le filtre local attribue par défaut le rôle réceptionniste, et `X-Local-Role: MEDECIN` sélectionne le médecin de démonstration. Ne pas exposer ce profil sur un réseau non fiable. L'interface P3 est intégrée au portail P1 ; son mode fictif exige aussi son profil `local`. H2 ne valide pas MySQL.

## Démarrage MySQL

Créer la base et les trois tables du périmètre officiel avec [les instructions et le script local](MYSQL_G4_INTEGRATION.md). Les tables de facturation P4 ne figurent pas dans le SQL officiel : leur proposition séparée exige l'accord préalable G1/P4. Sans elles, `ddl-auto=validate` échouera. Le service ne lance pas de migration ni de script SQL. Ne pas combiner `mysql` et `local`.

```powershell
cd ms-hospital-discharge
$dischargeCredential = Get-Credential -Message 'Compte MySQL de discharge_db'
$env:MYSQL_USER = $dischargeCredential.UserName
$env:MYSQL_PASSWORD = $dischargeCredential.GetNetworkCredential().Password
$env:MYSQL_HOST = 'localhost'
$env:MYSQL_PORT = '3306'
$env:MYSQL_DB = 'discharge_db'
$env:EUREKA_CLIENT_ENABLED = 'false'
mvn spring-boot:run '-Dspring-boot.run.profiles=mysql'
```

Configurer également les paramètres G1 et G4 ci-dessous. Retirer ensuite `Env:MYSQL_PASSWORD` et fermer le terminal. Les brouillons médicaux et la validation finale hors local restent indisponibles faute de contrat de stockage/publication G4 ; l'adaptateur HTTP de réception utilise des routes de lecture historiques non confirmées, sans clôture réelle confirmée. La facturation existante utilise des tarifs de démonstration et n'est pas un contrat G1 de facturation.

## Configuration par environnement

| Variable | Usage |
|---|---|
| `SERVER_PORT` | Port HTTP, défaut `8014`. |
| `MYSQL_USER`, `MYSQL_PASSWORD` | Identifiants obligatoires du profil `mysql`, sans valeur par défaut. |
| `MYSQL_HOST`, `MYSQL_PORT`, `MYSQL_DB` | Hôte, port et base ; défauts `localhost`, `3306`, `discharge_db`. |
| `MYSQL_URL` | Remplace l'URL JDBC complète ; la valeur par défaut utilise UTC. |
| `IDENTITY_JWK_SET_URI`, `IDENTITY_ISSUER`, `JWT_AUDIENCE` | JWKS, émetteur et audience du JWT G1 ; défauts de développement dans `application.yml`. |
| `G4_DPI_BASE_URL` | URL de base de l'adaptateur HTTP historique, défaut `http://localhost:8012` ; routes non confirmées. |
| `EUREKA_URL`, `EUREKA_PREFER_IP_ADDRESS`, `EUREKA_CLIENT_ENABLED` | Découverte Eureka ; le profil local désactive le client. |

Les propriétés `discharge.billing.*`, `discharge.g4.*` et `discharge.kafka.*` sont configurables par les conventions Spring Boot. Les tarifs sont fictifs ; l'événement Kafka est un aperçu, pas une publication. L'adaptateur HTTP utilise les délais `discharge.g4.connect-timeout-ms` et `read-timeout-ms`.

Pour les décisions ouvertes G1/G4 et la liste des contrats déjà constatés, consulter [API_REFERENCE.md](API_REFERENCE.md) et [SECURITE_G1.md](SECURITE_G1.md). Les documents de passation et audits sont historiques ; la référence actuelle fait foi.
