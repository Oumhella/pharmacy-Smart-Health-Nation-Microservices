# Persistance Discharge

Le profil `local` utilise H2 en mémoire et `create-drop`. Le profil `mysql` utilise `ddl-auto=validate` sans modifier le schéma. Les tables de facturation P4 ne figurent pas dans le SQL officiel : leur proposition séparée et les décisions nécessaires sont décrites dans [MYSQL_G4_INTEGRATION.md](MYSQL_G4_INTEGRATION.md). La validation Hibernate ne remplace pas la vérification des contraintes et de la compatibilité MySQL.

Les identifiants `BIGINT UNSIGNED` sont représentés par `Long` et sont donc limités à 9 223 372 036 854 775 807, inférieur au maximum MySQL non signé. Les enums sont persistés par nom. Les `DATETIME(3)` sont représentés par des `LocalDateTime` **interprétés en UTC** ; les appelants doivent convertir explicitement les instants en UTC et limiter leur précision aux millisecondes avant de les affecter. La configuration JDBC impose UTC pour la connexion MySQL. Les `created_at` et `updated_at` sont générés par MySQL, non écrits par Hibernate puis relus après insertion ou mise à jour ; avant synchronisation ils peuvent être nuls en mémoire. Les mises à jour qui ne modifient aucune colonne ne changent pas nécessairement `updated_at`.

Les étapes et événements possèdent chacun une relation paresseuse, obligatoire et unidirectionnelle vers le workflow, sans cascade. `details` est réservé aux informations techniques ou métier non cliniques ; les futurs services doivent appliquer cette règle. Les clés externes patient, séjour, médecin, hôpital et facture restent de simples références. La contrainte unique MySQL sur `encounter_id`, et non `existsByEncounterId`, est la garantie contre les doublons concurrents.

## Correspondance SQL / Java

| Table | Colonne SQL | Propriété Java |
|---|---|---|
| workflows | `id` | `id` |
| workflows | `patient_ins` | `patientIns` |
| workflows | `encounter_id` | `encounterId` |
| workflows | `doctor_inpe` | `doctorInpe` |
| workflows | `hospital_id` | `hospitalId` |
| workflows | `status` | `status` |
| workflows | `medical_validated_at` | `medicalValidatedAt` |
| workflows | `departure_confirmed_at` | `departureConfirmedAt` |
| workflows | `confirmed_by` | `confirmedBy` |
| workflows | `invoice_id` | `invoiceId` |
| workflows | `invoice_status` | `invoiceStatus` |
| workflows | `created_at` | `createdAt` |
| workflows | `updated_at` | `updatedAt` |
| steps | `id` | `id` |
| steps | `discharge_id` | `discharge.id` |
| steps | `step_type` | `stepType` |
| steps | `status` | `status` |
| steps | `completed_at` | `completedAt` |
| steps | `completed_by` | `completedBy` |
| steps | `updated_at` | `updatedAt` |
| events | `id` | `id` |
| events | `discharge_id` | `discharge.id` |
| events | `event_type` | `eventType` |
| events | `actor_id` | `actorId` |
| events | `details` | `details` |
| events | `created_at` | `createdAt` |

## Tests d'intégration reportés, non exécutés

Avec un MySQL 8 initialisé par le schéma officiel :

- Validation Hibernate du schéma, insertion et génération des identifiants.
- Unicité de `encounter_id` et de `(discharge_id, step_type)`, y compris les accès concurrents.
- Persistance et lecture des enums natifs MySQL et des clés étrangères.
- Valeurs UTC et précision milliseconde des dates, valeurs générées et leur relecture après insertion et mise à jour.
- Résolution et résultats des méthodes dérivées, tri stable et pagination.
- Application effective de `ON DELETE RESTRICT` pour étapes et événements.

Confirmer avec P4 la limite des identifiants, la convention UTC pour tous les producteurs et les besoins de tri et pagination. Le stockage et les autorisations d'accès aux événements restent à définir avec les services métier.
