# Audit P3 / P4 — état du merge

**Archive historique :** les commandes, résultats et constats ci-dessous reflètent l'état au moment du merge. Pour l'état et les commandes actuels, voir [README.md](README.md) et [API_REFERENCE.md](API_REFERENCE.md).

## Résolution et validation du merge

Cette section actualise les constats historiques ci-dessous, qui décrivent l'état avant résolution et ne représentent plus l'état du code fusionné.

Les huit conflits ont été résolus : `README.md` rassemble les instructions et distingue le profil local explicite du profil MySQL non validé ; `pom.xml` conserve Java 21, Spring Cloud, sécurité, H2, PDF et les dépendances des deux contributions ; `InvoiceStatus.java` conserve les valeurs SQL officielles ; `GlobalExceptionHandler.java` conserve les traitements P3 et P4 ; chacun des trois repositories réunit les méthodes P3 et P4 ; `application.yml` conserve la sécurité JWT et les configurations communes sans activer local par défaut.

Une seule application et une seule entité par table subsistent dans `domain/` ; les anciennes classes `entity/DischargeWorkflow`, `entity/DischargeStep`, `entity/DischargeEvent` et `DischargeApplication` ont été supprimées après adaptation des imports, mappers et tests. Les dates utilisent `Instant` et les callbacks des entités P4 ; les mappers P3 convertissent en UTC. La contrainte d'étape reprend le nom officiel. Ces choix restent à valider sur MySQL. Les repositories et l'interface `client/G4DpiClient` sont communs ; l'ancienne interface `client/g4/G4DpiClient` a été supprimée. Les adaptateurs local, mock et HTTP sont sélectionnés par profil ; les opérations médicales non définies du contrat HTTP échouent explicitement au lieu de simuler une publication réussie.

Le workflow persiste `NOT_CREATED`, `CREATED` ou `FAILED`. La facture P4 garde `GENERATED` et la conversion vers `CREATED` est explicite ; les réponses P4 continuent de présenter `GENERATED`. Les entités `DischargeInvoice` et `DischargeInvoiceLine` et la génération PDF restent présentes. Les tables supplémentaires `discharge_invoices` et `discharge_invoice_lines` ne sont pas dans le SQL officiel : migration, clés étrangères, contraintes, types et validation de schéma restent à décider avec P4 et G1. Les essais H2 ne valident pas MySQL.

En dehors du profil `local`, les API exigent un JWT G1 validé ; l'identité et les établissements proviennent de ses claims, jamais d'en-têtes d'identité non authentifiés. En local seulement, un filtre fournit une réceptionniste fictive par défaut et un médecin fictif avec `X-Local-Role: MEDECIN`. Le filtre, l'adaptateur local et les données de démonstration sont exclus des profils MySQL et production. Les droits et claims définitifs restent à confirmer avec G1. Le jeu fictif H2 est initialisé uniquement si la base est vide.

Les opérations médicales P3 (création `PREPARING`, quatre étapes, lecture et traçabilité) et administratives P4 restent dans l'application ; `WAITING_DEPARTURE` reste le passage vers la réception. Les interfaces sont conservées séparément. Dans le portail P1, seuls `app.js`, `discharge/discharge-api.js` et `discharge/discharge-ui.js` ont été adaptés pour sélectionner `?dischargeMode=local`, appeler le backend 8014 et envoyer le rôle local ; les modes existants restent disponibles. Les autres fonctionnalités P1 n'ont pas été modifiées dans cette résolution.

Validation sur l'arbre fusionné : les rapports Maven indiquent 61 tests réussis, dont les trois tests d'intégration P4 et deux nouveaux tests croisant les parcours P3/P4 ; les tests existants ont été conservés. Le démarrage Spring Boot `local` a ouvert H2 et les API sur 8014. Une création HTTP médecin a produit `PREPARING` et quatre étapes, puis la réception a lu le même dossier ; la facture HTTP a conservé `GENERATED` et son idempotence. Le test navigateur P1 en mode `mock` réussit : il ne contacte pas le backend. Les pages P1 et P4 répondent en HTTP ; un parcours complet des deux interfaces dans un navigateur connecté à H2 n'a pas été établi. Les tests ne prouvent pas l'intégration G1/G4 réelle ni la compatibilité MySQL. Aucun Docker ni MySQL n'a été démarré.

Depuis la racine du dépôt, lancer dans deux terminaux PowerShell :

```powershell
cd ms-hospital-discharge
mvn spring-boot:run '-Dspring-boot.run.profiles=local'
```

```powershell
cd ms-health-data-exchange/p1-portal
node src/test/discharge/static-demo-server.js
```

P4 : `http://localhost:8014/` ; P3 connecté à H2 : `http://127.0.0.1:4173/?dischargeMode=local` ; P3 démonstration isolée : `http://127.0.0.1:4173/?dischargeMode=mock`. Le port 4173 doit être libre. Le wrapper Windows nécessite le fichier jar de wrapper ou un téléchargement ; Maven installé a été utilisé pour la validation.

À confirmer avec P4 : migration des deux tables, règles de facturation et transitions administratives ; avec G1 : claims JWT, rôles, établissements et migration ; avec G4 : contrat réel des opérations médicales, clôture et erreurs. La politique de transitions P3 et la logique administrative P4 restent distinctes et leur harmonisation complète reste à examiner avant de considérer toutes les transitions validées. Aucun commit de merge n'a été créé.

Audit du 6 décembre 2026. Sources : arbre de travail en cours de merge, commits P3 `455cda9` et P4 `aff20c2` / `0cefabf`, passations jointes et schéma officiel G5. Les déclarations des passations ne sont pas considérées comme preuve d'exécution. Les tests des branches ci-dessous ont été exécutés dans des copies isolées sous `target`, pas dans l'application fusionnée.

## Constat Git

`develop` pointe sur `455cda9` et `MERGE_HEAD` sur `0cefabf` (`origin/main`). Le merge n'est **pas terminé** : huit fichiers sont non résolus : `README.md`, `pom.xml`, `domain/InvoiceStatus.java`, `exception/GlobalExceptionHandler.java`, les trois repositories de workflow/étape/événement et `application.yml`. De nombreuses modifications d'autres groupes sont déjà indexées ; elles n'ont pas été changées par cet audit. Aucun merge, commit, reset, rebase ou changement de branche n'a été effectué.

P4 a ajouté sur sa branche les contrôleurs de réception, de sortie administrative et de facture, les services de réception, facture/PDF et aperçu Kafka, les DTOs associés, le client G4 administratif local/HTTP, les profils local/MySQL, l'interface réceptionniste, les entités de facture et un test d'intégration H2. Le commit `0cefabf` supprime dix ébauches historiques situées hors de `src` avec `{{PACKAGE}}` ; ces ébauches ne faisaient pas partie du build P3. P4 ne partait pas du commit P3 : comparer les deux branches directement montre les fichiers P3 comme absents de la branche P4, mais **ce n'est pas une preuve de suppression par le merge**. Dans l'arbre de travail P3 reste présent, y compris ses contrôleurs, DTOs, mappers, tests, documents et son portail ; leur compatibilité avec P4 n'est pas réalisée.

## Vérification P3, état de l'arbre en cours de merge

| Étape | Statut | Constat vérifié |
|---|---|---|
| 1 — socle | BROKEN | `pom.xml` et `application.yml` en conflit ; deux classes `@SpringBootApplication`. P3 utilise Java 21 et Spring Cloud ; P4 Java 17, H2 runtime, OpenPDF et un autre Springdoc. |
| 2 — enums / transitions | PARTIALLY_IMPLEMENTED | Politique P3 et statuts de workflow présents ; `InvoiceStatus` en conflit `CREATED` / `GENERATED`. P4 n'appelle pas la politique commune. |
| 3 — JPA / repositories | BROKEN | Trois entités P3 `entity/` et trois entités P4 `domain/` mappent les mêmes tables ; trois repositories sont en conflit. Le choix des mappings et des dates n'est pas résolu. |
| 4 — DTOs / erreurs | PARTIALLY_IMPLEMENTED | DTOs et mappers médicaux P3 présents ; handler commun en conflit avec le handler `ApiException` P4. Les tests du commit P3 isolé passent, pas ceux du merge. |
| 5 — G4 | PARTIALLY_IMPLEMENTED | Deux interfaces `G4DpiClient` concurrentes et deux familles d'adaptateurs. Les opérations médicales simulées P3 et administratives P4 ne partagent pas le même contrat ni les mêmes fixtures. |
| 6 — création | BROKEN | Service, controller, transaction et tests P3 présents mais ne peuvent pas être compilés/démarrés dans l'arbre en conflit. En copie P3, les tests unitaires passent ; MySQL et rollback restent non testés. |
| 7 — UI / consultation | PARTIALLY_IMPLEMENTED | L'interface médecin et ses appels `/api/v1/discharge/**` sont présents dans le portail P1 ; les contrôleurs de lecture P3 restent présents. Le mode démo/API n'a pas été testé de bout en bout dans le merge ; le backend n'est pas compilable. |

Le `POST /api/v1/discharge`, `GET /api/v1/discharge/{id}`, `GET /api/v1/discharge/{id}/context` et `GET /api/v1/discharge/my` sont définis dans le contrôleur P3. Ils ne sont pas fonctionnels dans l'arbre non résolu. Le Gateway possède la route `/api/v1/discharge/**`, mais le portail P1 utilise une URL relative et le routage de son origine vers le Gateway n'est pas démontré. Le mock JWT P1 et le JWT G1 attendu par P3 ne sont pas interchangeables. Aucun proxy P1 vers Discharge n'a été démontré.

## Domaine et SQL

Le SQL officiel crée uniquement `discharge_workflows`, `discharge_steps`, `discharge_events` pour Discharge. Le script partagé actuellement indexé définit les mêmes trois tables Discharge, à la différence de commentaires/espaces ; les différences Exchange sont hors périmètre. Il ne contient pas les deux tables P4.

- `discharge_workflows` : toutes les colonnes officielles existent dans chacune des deux classes. La contrainte unique `encounter_id` est déclarée par les deux. P3 représente les dates `DATETIME(3)` par `LocalDateTime` UTC et laisse MySQL générer les dates automatiques ; P4 utilise `Instant` et des callbacks `@PrePersist` / `@PreUpdate`. La précision milliseconde, les types JDBC et `validate` doivent être testés sur MySQL. Les identifiants Java `Long` ne couvrent pas toute la plage `BIGINT UNSIGNED`.
- `discharge_steps` : mêmes colonnes, association obligatoire LAZY et absence de cascade de suppression. L'unicité est présente dans les deux mappings mais P3 utilise le nom officiel `uq_discharge_step`, P4 `uk_discharge_step_type`. `updated_at` est généré par MySQL côté P3 et par callback côté P4. Les index SQL ne sont pas tous déclarés dans les annotations ; leur présence effective ne peut pas être conclue sans base réelle.
- `discharge_events` : mêmes colonnes, FK obligatoire LAZY, sans cascade de suppression ; différences de gestion du temps analogues. Le SQL impose `ON DELETE RESTRICT ON UPDATE CASCADE`, à vérifier sur une vraie base ; les annotations ne prouvent pas ces clauses.
- `invoice_status` du workflow officiel autorise `NOT_CREATED`, `CREATED`, `FAILED`. P4 écrit `GENERATED` dans le workflow et ses factures et l'interface l'affiche. `GENERATED` n'est pas autorisé par le schéma officiel : les tests H2 P4 ne prouvent pas qu'une écriture MySQL réussira.
- P4 ajoute `discharge_invoices` et `discharge_invoice_lines`, avec numéro unique, une facture par `discharge_id`, lignes et montants. Elles n'existent pas dans le SQL fourni ; `discharge_id` est un `Long` simple sur la facture, sans relation JPA déclarant une FK vers le workflow. Le schéma officiel ne permet pas de conclure aux contraintes de ces nouvelles tables. Leur conservation, leur propriété et leur migration sont à décider avec P4 et G1. Aucune table n'est supprimée ici.

## Sécurité, profils et échange P3 → P4

P3 valide un JWT Resource Server et extrait `uid`, `roles`, `inpe`, `etablissement_actif` et `etablissements` ; la préparation est limitée provisoirement au médecin et à l'établissement du séjour. P4 lit des en-têtes `X-User-*` et `X-Active-Hospital` sans les lier à une identité vérifiée. Sans profil actif ou avec `local`, il peut utiliser une identité réceptionniste fictive. Le code P4 seul ne prouve pas que les en-têtes sont authentifiés par le Gateway : risque d'usurpation si l'accès direct ou des en-têtes client sont possibles. L'application P3 seule exige une authentification sur toute route non explicitement publique, y compris `/api/reception/**` et la page statique ; l'interface P4 n'envoie pas de Bearer token. La compatibilité effective et les 401/403 intégrés ne sont donc pas démontrés. Le Gateway observé route `/api/v1/discharge/**` mais aucune route `/api/reception/**` n'a été identifiée.

Le profil P4 `local` utilise H2 mémoire et `create-drop`, son seeder est annoté `@Profile("local")` ; son fichier commun P4 choisit `local` par défaut. Le client G4 local est choisi par une propriété avec `matchIfMissing=true`, indépendamment d'un profil : ce n'est pas une garantie de confinement en production. `mysql` configure `ddl-auto=validate`, MySQL et le client G4 HTTP, avec des valeurs locales par défaut, dont un mot de passe ; il est incompatible avec les tables/statuts non présents dans le SQL officiel. Ne pas considérer H2 comme validation MySQL.

P4 liste les workflows par établissement/statut et peut donc récupérer `WAITING_DEPARTURE` ; ses tests isolés emploient des workflows initialisés par son seeder, pas une validation P3 réelle. Sa confirmation refuse les statuts autres que `WAITING_DEPARTURE` / `WAITING_G4_SYNC`, puis met `COMPLETED` si `closeEncounter` renvoie true. Elle ne vérifie pas elle-même la checklist médicale ; elle repose sur la validation P3 future. Le client local retourne true sans mutation d'Encounter ; le client HTTP renvoie actuellement false pour la clôture, et `findEncounterById` renvoie systématiquement vide. Les quatre étapes satisfaites, `medicalValidatedAt`, l'événement médical et la confirmation G4 devront être testés ensemble après implémentation future ; aucune validation médicale n'a été ajoutée ici.

## Proposition de résolution à examiner avant modification

1. Garder **un seul jeu d'entités** sous `domain/` et un seul point d'entrée Spring ; adapter les imports et mappers P3, réunir les méthodes nécessaires des trois repositories et conserver les requêtes P4. Définir une convention UTC/millisecondes et la stratégie des dates automatiques ; conserver les contraintes et noms officiels. Ne pas supprimer les entités de facture P4 en attendant la décision de schéma.
2. Réunir les handlers d'erreur en conservant les codes et formats nécessaires aux deux clients. Préserver les routes médicales et réceptionnistes ; ne pas présenter un format comme unique avant d'avoir décidé la compatibilité avec l'UI P4.
3. Réunir les interfaces G4 en conservant les cinq opérations P4 et les opérations médicales P3 déjà simulées. Garder les adaptateurs locaux explicitement confinés au profil local/test ; aucun appel médical réel ne sera inventé. Vérifier l'absence de fuite de données patient dans les logs HTTP G4 actuels.
4. Pour la facturation, proposition à valider avec P4/G1 : préserver `GENERATED` dans le contrat administratif si nécessaire, mais traduire explicitement le statut du **workflow** vers `CREATED` pour le SQL officiel ; décider séparément du statut et du stockage des factures P4 et de migrations versionnées. Une conversion ne suffit pas à rendre les deux nouvelles tables conformes au schéma actuel. Aucun changement de logique de facturation ou du SQL ne doit être appliqué avant cet accord.
5. Unifier la validation JWT et la séparation des rôles côté backend. Les identités et en-têtes fictifs doivent être confinés à un profil local explicite ; en environnement réel refuser les headers non authentifiés et vérifier l'établissement depuis les claims. Adapter ensuite l'UI réceptionniste, sans modifier ou désactiver les contrôles de production. À coordonner avec P4/G1.
6. Conserver les deux interfaces pour l'instant. Proposer une route Gateway pour `/api/reception/**` et un accès du portail P1 au Gateway, avec tests ; ne modifier aucun fichier des autres groupes sans coordination.

Ces propositions affectent les composants communs, la sécurité, le contrat G4 ou le comportement de facturation : elles ne sont pas appliquées dans cet audit. Les huit conflits restent non résolus. Une harmonisation complète exige une décision sur les factures et les contrats partagés ; aucun résultat de build fusionné ne peut être promis avant cela.

## Tests réels

- Arbre en merge : `mvn -o test` échoue avant compilation, `pom.xml` contient des marqueurs de conflit ; aucun test fusionné n'a été exécuté. Le wrapper `mvnw.cmd test` a échoué à démarrer Maven dans cet environnement (`Indexation impossible dans un tableau Null`), avant de lire le POM.
- Copie isolée du commit P3 `455cda9` : compilation et 54 tests unitaires ciblés réussis. Ils couvrent notamment création, étapes, contrôleur MockMvc isolé, contexte JWT, G4 mock et lecture ; ni MySQL ni rollback réel ne sont testés.
- Copie isolée du commit P4 `0cefabf` : 3 tests `DischargeReceptionIntegrationTest` réussis avec H2 local après téléchargement de dépendances Maven. Ils couvrent recherche/création de séjour simulée, facture répétée, type MIME PDF, départ et isolation établissement. Le contenu du PDF, les JWT réels, la concurrence et MySQL ne sont pas validés. L'exécution ne prouve rien sur le merge.
- Portail médecin : 2 tests Node du client démo/API passent dans l'arbre courant ; 1 test Chrome sans fenêtre de la démonstration passe également (liste, filtre, création fictive, détail et doublon, sans appel API). L'aperçu statique était déjà actif sur le port 4173 ; une tentative de démarrage supplémentaire a échoué car ce port était occupé. Cela ne vérifie ni les fonctionnalités P1 connectées ni le backend fusionné. L'interface réceptionniste P4 n'a pas été vérifiée au navigateur pendant cet audit.

Les archives de travail et rapports Surefire des copies se trouvent sous `ms-hospital-discharge/target/audit-p3` et `target/audit-p4` (fichiers de build ignorés par Git).

## Lancement après résolution, non vérifié sur le merge

La commande P4 attendue est `cd ms-hospital-discharge; .\mvnw.cmd spring-boot:run` avec l'interface sur `http://localhost:8014/`, mais le wrapper a échoué ici et les conflits empêchent le démarrage. La commande P3 d'aperçu statique est `cd ms-health-data-exchange/p1-portal; node src/test/discharge/static-demo-server.js`, puis `http://127.0.0.1:4173/?dischargeMode=mock#/doctor/discharges`. Cet aperçu est fictif et ne démontre pas la connexion au backend.

**Décision : pas prêt pour l'étape 8** tant que le merge, l'unification du modèle, la propriété de la facturation et les protections d'accès n'ont pas été résolus et testés ensemble.
