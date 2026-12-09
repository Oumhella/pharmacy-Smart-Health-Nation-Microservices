# Validation médicale et passage à la réception — étape 12

Le médecin autorisé confirme explicitement sa décision par `POST /api/v1/discharge/{id}/validate`. Le service prend le même verrou de ligne du workflow que les services documentaires, puis réévalue `DischargeChecklistService.evaluate(id)` dans la même transaction avant toute transition. Les trois documents doivent être disponibles et valides, le séjour hospitalier actif et associé au même établissement et au même médecin, et le workflow modifiable. La checklist ne remplace pas le jugement du médecin.

En une transaction JPA, l'opération applique la politique existante `PREPARING → WAITING_MEDICAL_VALIDATION → WAITING_DEPARTURE` (ou seulement la seconde transition si déjà en attente), complète `MEDICAL_DECISION`, renseigne `medicalValidatedAt` et crée un unique événement `MEDICAL_VALIDATED`. Elle ne modifie pas la facturation, `confirmedBy` ni `departureConfirmedAt` ; aucun départ n'est confirmé. Le statut `PRESCRIPTION=NOT_APPLICABLE` est préservé. Une répétition reçoit 409 et ne modifie pas la date de validation. Les documents restent consultables mais ne peuvent plus être modifiés après validation.

La capacité de validation est un bean actif **exclusivement** avec `local & !mysql & !prod & !production`. Dans ce profil, les documents et l'éventuelle observation sont stockés en mémoire ; la réponse précise `localSimulation=true` et `publishedToG4=false`. Aucune publication officielle n'est effectuée. Hors local, la validation échoue explicitement avec 503 tant qu'un contrat et une publication G4 réels ne sont pas disponibles. Le stockage mémoire n'est pas transactionnel : si la transaction JPA échoue, l'observation locale précédente est restaurée. Le verrou de ligne et la compensation protègent le scénario mono-instance avec H2 ; une panne de processus, des instances multiples, la persistance réelle et une transaction distribuée avec G4 ne sont pas couvertes.

## API

```http
POST /api/v1/discharge/4/validate
Content-Type: application/json

{"confirmed":true,"observations":"Observation fictive facultative"}
```

La réponse 200 comprend `dischargeId`, `status=WAITING_DEPARTURE`, `progressPercentage=100`, `medicalValidatedAt`, `medicalDecisionStatus=COMPLETED`, `completedBy`, `localSimulation=true`, `publishedToG4=false` et les observations autorisées. `GET /api/v1/discharge/{id}/decision` consulte la décision locale après validation. Le médecin et l'établissement proviennent de l'identité authentifiée, jamais du corps. 400 signifie confirmation absente ou données invalides ; 401 une identité absente ; 403 un rôle ou établissement interdit ; 404 un dossier absent ; 409 des prérequis incomplets, une répétition ou un état incompatible ; 503 une dépendance ou publication indisponible.

`MEDICAL_VALIDATED` ne contient ni document ni observation. La réception peut voir le même workflow à `WAITING_DEPARTURE`, facturer et confirmer le départ par ses endpoints existants. Les services de facturation et de départ refusent également un dossier dont la date de validation médicale manque. Les actes et tarifs locaux restent fictifs.

## Scénario local commun

Le médecin fictif `DOC-LOCAL-001` / `TEST-INPE-001` et la réceptionniste fictive `REC-LOCAL-001` disposent du contexte `HOSP-001` pour le patient `TEST-INS-001` et le séjour `ENC-001`. Pour préserver les exemples P4 historiques, la réceptionniste locale peut aussi utiliser `CHU-TET-01` ; l'identité de test `REC-OTHER-01` est limitée à `CHU-CASA-01`. La sélection locale d'établissement utilise un cookie non clinique, interprété uniquement par le filtre du profil local ; les en-têtes et cookies fictifs n'autorisent rien en production. L'adaptateur G4 local partage désormais le séjour `ENC-001` avec la réception et marque son statut `finished` lors de la clôture simulée. Ces données et tarifs ne sont pas des données réelles.

Les démarrages actuels et la configuration du portail figurent dans [README.md](README.md) et [SECURITE_G1.md](SECURITE_G1.md). Réception même établissement : `http://localhost:8014/?localHospital=HOSP-001`. Pour les exemples P4 historiques : `http://localhost:8014/?localHospital=CHU-TET-01`. Le redémarrage détruit la base H2 et les documents locaux.

Les contrats d'identité G1, la publication documentaire G4, les migrations MySQL et la concurrence multi-instance restent à confirmer avec G1, G4 et P4.

Résultats locaux : la suite Maven complète a réussi avec 80 tests. Le test d'intégration H2 crée et prépare un dossier P3, vérifie la checklist, les validations simultanées, l'accès P4 au même identifiant, la facture idempotente, le PDF, le départ simulé et la consultation verrouillée. Une course entre modification d'un document et validation est également testée dans une instance locale : une seule des deux opérations peut réussir. Le parcours navigateur sur une instance isolée couvre les deux interfaces, la confirmation explicite, le PDF et le retour médecin ; trois tests JavaScript de non-régression réussissent. Ces tests ne démontrent pas une panne G4 réseau réelle, un contrat G1 réel ni la concurrence entre plusieurs instances.
