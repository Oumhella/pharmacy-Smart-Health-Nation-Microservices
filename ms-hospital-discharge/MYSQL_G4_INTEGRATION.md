# MySQL local et préparation G4 — étape 13

Cette préparation ne valide ni MySQL ni G4 : aucun serveur MySQL n'a été démarré et aucun test n'a été créé ou exécuté. La compilation hors ligne `mvn -o '-Dmaven.test.skip=true' compile` a réussi sans compiler ni exécuter les tests. Le profil `local` H2 reste distinct. Le profil `mysql` utilise les identifiants `MYSQL_USER` et `MYSQL_PASSWORD`, sans valeur par défaut, et Hibernate `ddl-auto=validate`. `MYSQL_HOST`, `MYSQL_PORT` et `MYSQL_DB` sont facultatifs ; `MYSQL_URL` peut remplacer l'URL JDBC complète. L'URL par défaut demande une session UTC. `MySqlProfileGuard` refuse le cumul des profils `local` et `mysql` et refuse un `ddl-auto` différent de `validate` lorsque `mysql` est actif, avant l'initialisation de la base. Ce garde n'a pas été exécuté ici.

## Schéma et décisions en attente

Le fichier [001_discharge_official_local.sql](sql/001_discharge_official_local.sql) contient uniquement la création de `discharge_db` et un extrait des trois tables officielles `discharge_workflows`, `discharge_steps` et `discharge_events`, sans modifier le fichier SQL officiel. Il utilise `CREATE ... IF NOT EXISTS` : il ne met pas à niveau une base existante et ne vérifie pas qu'une table préexistante correspond au schéma. Ne pas supprimer une base ni réutiliser aveuglément une base déjà remplie.

Le SQL officiel attribue les factures à G1 et ne crée pas les tables `discharge_invoices` et `discharge_invoice_lines` actuellement mappées et utilisées par P4/G5. Sans ces tables, `ddl-auto=validate` doit échouer au démarrage, y compris si seul le parcours P3 est envisagé. Le fichier [002_p4_invoice_local_proposal.sql](sql/002_p4_invoice_local_proposal.sql) est une **proposition séparée et non exécutée** pour reproduire localement les mappings P4 existants. Il ne décide ni d'un transfert de propriété ni d'une migration officielle : sa création et son utilisation exigent l'accord préalable de G1 et P4. La clé `discharge_id` est unique mais n'a pas de clé étrangère vers le workflow, conformément au mapping actuel ; ce choix et les règles de suppression sont à confirmer. Les montants et tarifs de démonstration ne constituent pas un contrat de facturation G1.

Les valeurs Java des trois enums de workflow/étape correspondent à celles du SQL officiel. `discharge_workflows.invoice_status` conserve strictement `NOT_CREATED`, `CREATED`, `FAILED` ; la facture P4 utilise séparément `GENERATED`, converti en `CREATED` pour le workflow. La table de facture proposée utilise donc `ENUM('GENERATED')`, sans ajouter cette valeur à l'enum officiel. Les colonnes officielles `BIGINT UNSIGNED` dépassent la plage de `Long` Java. Les dates officielles sont `DATETIME(3)` et les entités utilisent `Instant` avec callbacks Java : correspondance JDBC/Hibernate, précision, arrondi et fuseaux doivent être vérifiés sur MySQL 8. Le schéma proposé utilise aussi `DATETIME(3)` pour la facture ; la compatibilité du dialecte, des types d'enum et du validateur Hibernate reste à vérifier, aucune réussite n'est garantie. `validate` ne remplace pas une vérification des contraintes, index, actions des clés étrangères, valeurs d'enum ou droits. Les repositories emploient notamment un verrou pessimiste sur le workflow ; son comportement concurrent réel reste à valider sur MySQL.

Le stockage des comptes rendus, ordonnances, consignes et décisions médicales est exclusivement en mémoire sous le profil H2 `local`. Il n'est pas activé avec `mysql` ; aucun contenu médical n'est ajouté à `discharge_db`. En conséquence, les fonctions médicales nécessitant ces documents, dont la validation finale, ne fonctionnent pas en profil `mysql` tant que le stockage documentaire G4 et la publication réelle ne sont pas confirmés. Les identités fictives et l'adaptateur G4 local ne sont pas activés avec `mysql`. Un JWT G1 valide et un contrat G4 sont nécessaires pour les fonctionnalités correspondantes.

## Création manuelle depuis PowerShell

Depuis `ms-hospital-discharge`, avec MySQL 8 déjà installé et démarré par l'utilisateur et `mysql.exe` disponible dans le `PATH` :

```powershell
$env:MYSQL_ADMIN_USER = Read-Host 'Utilisateur administrateur MySQL'
mysql --user=$env:MYSQL_ADMIN_USER --password --default-character-set=utf8mb4 --execute="source sql/001_discharge_official_local.sql"
```

Le client demande le mot de passe administrateur. Ce script crée la base et les trois tables officielles, pas les autres bases G5. L'utilisateur doit disposer d'un compte applicatif créé séparément avec les droits appropriés sur `discharge_db`. Après accord G1/P4 seulement, et uniquement pour une base locale de démonstration, la proposition P4 peut être examinée puis éventuellement exécutée :

```powershell
mysql --user=$env:MYSQL_ADMIN_USER --password --default-character-set=utf8mb4 --execute="source sql/002_p4_invoice_local_proposal.sql"
```

Pour lancer le service, ouvrir un autre terminal dans `ms-hospital-discharge` :

```powershell
$mysqlCredential = Get-Credential -Message 'Compte applicatif MySQL pour discharge_db'
$env:MYSQL_USER = $mysqlCredential.UserName
$env:MYSQL_PASSWORD = $mysqlCredential.GetNetworkCredential().Password
$env:MYSQL_HOST = 'localhost'
$env:MYSQL_PORT = '3306'
$env:MYSQL_DB = 'discharge_db'
$env:EUREKA_CLIENT_ENABLED = 'false'
mvn spring-boot:run "-Dspring-boot.run.profiles=mysql"
```

Adapter le compte, l'hôte, le port, le certificat et l'URL JDBC à l'installation. La valeur par défaut n'active pas explicitement `useSSL=false` ni `allowPublicKeyRetrieval=true` ; une configuration TLS/authentification MySQL peut être nécessaire via `MYSQL_URL`. Configurer aussi `IDENTITY_JWK_SET_URI`, `IDENTITY_ISSUER`, `JWT_AUDIENCE` et `G4_DPI_BASE_URL` selon les contrats réellement fournis. Les variables de mot de passe restent dans le processus PowerShell : à la fin, retirer `Env:MYSQL_PASSWORD`, supprimer la variable `mysqlCredential` et fermer le terminal. Ne jamais associer le profil `local` au profil `mysql`.

## Contrat G4

Le dépôt `ms-mdp-clinique` ne contient qu'un README et une route de gateway envisagée `/fhir/v1/mdp/**`, sans implémentation ni OpenAPI confirmant les opérations. `doc/payloads/EXPECTED-services-transversaux.json` décrit une attente G1, pas un accord de contrat ni un service disponible. Les appels existants `HttpG4DpiClient` vers `/fhir/Patient/{ins}` et `/fhir/Encounter?patient={ins}` sont des hypothèses historiques non validées ; ils ne sont pas une intégration confirmée. Aucun nouvel endpoint n'a été inventé ou implémenté.

À confirmer avec G4 : recherche patient par INS et autorisations ; lecture du séjour par identifiant, classe, statut, établissement et médecin ; résumé clinique ; création, lecture, modification et reprise des brouillons de compte rendu, ordonnance et consignes ; décision médicale et justification de non-applicabilité ; publication définitive, accusé durable et idempotence ; clôture du séjour, erreurs et reprise ; version FHIR, profils, identifiants, URL, authentification et délais. `findEncounterById` de l'adaptateur HTTP renvoie actuellement `Optional.empty()` parce que la route n'est pas implémentée : ce résultat ne prouve pas que le séjour est absent. En particulier, la facturation P4 existante applique un forfait de démonstration lorsqu'aucun séjour n'est fourni ; elle ne doit pas être considérée comme une facturation réelle fiable dans cette situation. `closeEncounter` renvoie `false` tant que la clôture n'est pas confirmée ; les opérations médicales non implémentées échouent explicitement. Le garde de validation médicale hors local empêche d'annoncer une publication réelle fictive.

Avec G1/P4 : décider la propriété des factures, le schéma et les migrations, l'idempotence concurrente et le contrat de facturation, ainsi que les identités, établissements, rôles et droits. Avec G4 : confirmer l'intégralité des contrats ci-dessus avant de remplacer les adaptateurs provisoires et d'autoriser une validation réelle.
