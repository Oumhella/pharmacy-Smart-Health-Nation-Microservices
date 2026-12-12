# Données de démonstration (`seed/`)

Ce dossier contient des scripts SQL et des données de référence JSON **autonomes, idempotents et 100 % fictifs** pour précharger l'environnement de démonstration sans modifier les migrations Flyway de production.

---

## 1. Contenu du dossier

| Fichier | Cible | Rôle |
|---|---|---|
| [`mysql/01-identite-ins-demo.sql`](mysql/01-identite-ins-demo.sql) | MySQL 8.4 (`identity_db`) | Citoyens DGSN (`VALID` / `STOLEN`), patients MPI (`INS-*`), IPP hospitaliers et consentements Loi 09-08. |
| [`postgres/01-facturation-amo-demo.sql`](postgres/01-facturation-amo-demo.sql) | PostgreSQL 16 (`facturation_amo`) | 5 FSE pharmacie (`VALIDEE`, `RECUE`, `REJETEE`, `PAID`) + 3 FSE consultation V12 + traces de paiement V11 associées. |
| [`postgres/02-ia-fraude-demo.sql`](postgres/02-ia-fraude-demo.sql) | PostgreSQL 16 (`db_ia_fraude`) | Dossiers de revue fraude (`PENDING_REVIEW`, `AUTO_APPROVED`, `APPROVED`), soumissions statistiques et historique de fréquence. |
| [`reference/ngap-tariffs.json`](reference/ngap-tariffs.json) | Référence JSON (`amo.rules`) | Tarifs TNR/NGAP et taux AMO (`0.70`, `0.80`, `1.00`) alignés sur `ms-facturation-amo/src/main/resources/application.yml` + exemples `/api/v1/fse/liquidate`. |
| [`seed.ps1`](seed.ps1) | Loader PowerShell | Exécute les scripts SQL sur les 3 bases Docker Compose locales (`MySql`, `Postgres`, `Fraude`) — réexécutable sans erreur. |

---

## 2. Prérequis & exécution (PowerShell)

Les schémas doivent déjà exister : démarrez les bases Docker Compose, laissez `fraude-db-init` initialiser `db_ia_fraude` (`ms-ia-fraude/schema_historique.sql`), et lancez une fois chaque service Spring Boot pour appliquer les migrations Flyway (`ms-identite-ins` V1–V8, `ms-facturation-amo` V1/V10/V11/V12).

### Tout charger d'un coup

```powershell
# Depuis la racine du dépôt
.\seed\seed.ps1
```

### Scénario complet G2 : citoyens, pharmaciens et pharmacies

Après le démarrage des conteneurs `ms-identite-ins`, `ms-identite-ins-mysql`,
`ms-pharmacy-sentinel` et `ms-pharmacy-sentinel-pharmacy-db-1`, exécutez :

```powershell
.\seed\seed-g2-demo.ps1
```

Ce scénario est idempotent et ne supprime aucun volume. Il crée les comptes
ordinaires avec connexion CIN + OTP, dont plusieurs comptes cumulant les rôles
`PATIENT` et `PHARMACIEN`, un compte `ADMIN_PHARMACIE`, les identités MPI
associées, quatre pharmacies, cinq médicaments, les stocks, une rupture et deux
demandes d'intégration. Le `SUPER_ADMIN` reste le compte de développement
créé depuis `SUPER_ADMIN_EMAIL` et `SUPER_ADMIN_PASSWORD`.

### Charger une seule base

```powershell
# MySQL uniquement (ms-identite-ins)
.\seed\seed.ps1 -Target MySql

# PostgreSQL uniquement (ms-facturation-amo)
.\seed\seed.ps1 -Target Postgres

# PostgreSQL fraude uniquement (ms-ia-fraude)
.\seed\seed.ps1 -Target Fraude
```

### Commandes manuelles par base (`docker compose exec`)

**MySQL (`ms-identite-ins`, service `mysql`, base `identity_db`) :**
```powershell
Set-Location ms-identite-ins
Get-Content -Raw -Encoding UTF8 ..\seed\mysql\01-identite-ins-demo.sql | docker compose exec -T -e MYSQL_PWD=identity mysql mysql -u identity identity_db
```

**PostgreSQL (`ms-facturation-amo`, service `postgres`, base `facturation_amo`) :**
```powershell
Set-Location ms-facturation-amo
Get-Content -Raw -Encoding UTF8 ..\seed\postgres\01-facturation-amo-demo.sql | docker compose exec -T postgres psql -v ON_ERROR_STOP=1 -U facturation -d facturation_amo
```

**PostgreSQL Fraude (`docker-compose.yml` racine, service `postgres-fraude`, base `db_ia_fraude`) :**
```powershell
# Depuis la racine du dépôt
Get-Content -Raw -Encoding UTF8 .\seed\postgres\02-ia-fraude-demo.sql | docker compose exec -T -e PGPASSWORD=fraude-dev postgres-fraude psql -v ON_ERROR_STOP=1 -U fraude -d db_ia_fraude
```

> **Note cohabitation avec `DevDataSeeder` (`ms-identite-ins`) :**
> Tous les `INSERT` utilisent `INSERT IGNORE` (MySQL) ou `ON CONFLICT DO NOTHING` (PostgreSQL). Les lignes partagées avec `DevDataSeeder` (`AB123456`, `CD789012`, `EF345678`, `ST999999`) sont ignorées proprement si déjà présentes, et les cas complémentaires (`TAZI Karim` côté MPI, `MANSOURI Nadia` droits fermés) sont ajoutés sans doublon.

---

## 3. Cas DGSN disponibles (`ms-identite-ins`)

`DgsnService.verifyCnie(...)` retourne **`NOT_FOUND`** naturellement dès qu'une CNIE est absente de `dgsn_citizen` : aucune fausse ligne `NOT_FOUND` n'est donc insérée en base.

| CNIE | Statut DGSN | Patient MPI associé | Usage démo |
|---|---|---|---|
| `AB123456` | `VALID` | `INS-MA-2026-88492014` (CNSS, droits ouverts) + doublon `88492099` | Cas nominal + désambiguïsation doublon CNIE |
| `CD789012` | `VALID` | `INS-MA-2026-77120345` (CNOPS, ALD 100 %) | Cas ALD remboursé à 100 % |
| `EF345678` | `VALID` | `INS-MA-2026-66310982` (CNSS, droits ouverts) | Cas valide secondaire |
| `GH456789` | `VALID` | `INS-MA-2026-55901122` (CNOPS, `droits_ouverts = 0`) | Rejet AMO `422 DROITS_FERMES` |
| `ST999999` | `STOLEN` | *(aucun)* | Alerte CNIE déclarée volée |
| `ZZ000000` | `NOT_FOUND` | *(absente de `dgsn_citizen`)* | CNIE inconnue du simulateur DGSN |

---

## 4. Démo du consommateur `paiement.ordonne` (`fse_id` préchargés)

Le script PostgreSQL insère deux FSE au statut **`VALIDEE`** prêtes à recevoir un événement Kafka sur `paiement.ordonne` :

| `fse_id` | Patient `ins` | Statut initial | Montant facturé | Usage démo |
|---|---|---|---|---|
| **`FSE-DEMO-VAL-001`** | `INS-MA-2026-88492014` | `VALIDEE` | `250.00` (AMO `105.00`) | Transition `VALIDEE -> PAID` + idempotence |
| **`FSE-DEMO-VAL-002`** | `INS-MA-2026-77120345` | `VALIDEE` | `300.00` (AMO `300.00`) | Transition `VALIDEE -> REJECTED` (`RIB invalide`) |

*(Sont aussi préchargées : `FSE-DEMO-REC-003` en `RECUE`, `FSE-DEMO-REJ-004` en `REJETEE`, `FSE-DEMO-PAID-005` déjà en `PAID`, ainsi que les FSE consultation V12 `FSE-DEMO-CONS-VAL-001` en `VALIDEE`, `FSE-DEMO-CONS-PAID-002` en `PAID` et `FSE-DEMO-CONS-REJ-003` en `REJETEE`, et leurs dossiers correspondants dans `db_ia_fraude`.)*

### Exemples `kafka-console-producer` (PowerShell, depuis `ms-facturation-amo`)

**1. Envoyer un paiement `PAID` sur `FSE-DEMO-VAL-001` (envoyer 2 fois pour montrer l'idempotence) :**
```powershell
$paidMsg = '{"event_id":"44444444-4444-4444-4444-444444444444","type":"paiement.ordonne","version":1,"occurred_at":"2026-11-29T23:45:00Z","fse_id":"FSE-DEMO-VAL-001","payment_reference":"PAY-SEED-VAL-001","status":"PAID","montant":105.00,"motif":null}'

$paidMsg | docker compose exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic paiement.ordonne
$paidMsg | docker compose exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic paiement.ordonne
```

**2. Envoyer un paiement `REJECTED` sur `FSE-DEMO-VAL-002` :**
```powershell
$rejectedMsg = '{"event_id":"55555555-5555-5555-5555-555555555555","type":"paiement.ordonne","version":1,"occurred_at":"2026-11-29T23:46:00Z","fse_id":"FSE-DEMO-VAL-002","payment_reference":"PAY-SEED-VAL-002","status":"REJECTED","montant":300.00,"motif":"RIB invalide"}'

$rejectedMsg | docker compose exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic paiement.ordonne
```

**3. Vérifier l'état résultant dans PostgreSQL :**
```powershell
docker compose exec -T postgres psql -U facturation -d facturation_amo -c "SELECT fse_id, statut_fse FROM fse_pharmacy WHERE fse_id LIKE 'FSE-DEMO-%' ORDER BY fse_id;"
docker compose exec -T postgres psql -U facturation -d facturation_amo -c "SELECT fse_id, payment_reference, status, motif FROM payment_trace WHERE fse_id LIKE 'FSE-DEMO-%' ORDER BY fse_id;"
```
