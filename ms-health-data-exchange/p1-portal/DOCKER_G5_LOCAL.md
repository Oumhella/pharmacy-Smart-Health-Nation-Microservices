# G5 avec Docker en local

Cette configuration sert le portail G5 commun, le service de sorties et Medical Scribe. MySQL appartient à une installation Docker séparée, avec son propre volume ; il ne modifie pas l'instance MySQL ou XAMPP de l'ordinateur. Les identités, le DPI et l'IA sont fictifs. Ce mode est réservé au développement local et ne convient pas aux données réelles ni à un déploiement de production.

Prérequis : Docker Desktop démarré, accès Internet aux registres et espace disponible. Si une application locale utilise déjà le port 8013, arrêtez-la ou choisissez un autre `G5_PORTAL_PORT`.

Depuis la racine du dépôt dans PowerShell :

```powershell
cd .\ms-health-data-exchange\p1-portal
Copy-Item .\g5.env.example .\g5.env.local
notepad .\g5.env.local
```

Remplacez les deux valeurs par un mot de passe MySQL local et un secret JWT local d'au moins 32 octets. Le fichier `g5.env.local` est ignoré par Git. Ensuite :

```powershell
docker compose --env-file g5.env.local -f docker-compose.g5-local.yml up --build -d
docker compose --env-file g5.env.local -f docker-compose.g5-local.yml ps
docker compose --env-file g5.env.local -f docker-compose.g5-local.yml logs -f portal discharge scribe
```

Ouvrez http://127.0.0.1:8013/ et choisissez le compte de démonstration médecin ou réceptionniste. Si vous avez changé `G5_PORTAL_PORT`, utilisez ce port. Le portail est le seul service publié, uniquement sur l'interface locale ; MySQL, Scribe et le service de sorties communiquent par le réseau Docker du projet. La construction du portail inclut les composants Scribe existants.

MySQL initialise `exchange_db` et crée une base `scribe_db` vide au premier démarrage du volume. Flyway installe les tables Scribe. Les données MySQL persistent après l'arrêt des conteneurs. Les sorties utilisent H2 en mémoire : leurs données sont perdues au redémarrage du service. Le script officiel n'est pas modifié. L'initialisation MySQL ne se rejoue pas sur un volume existant ; une modification ultérieure du mot de passe dans le fichier d'environnement ne change pas automatiquement le mot de passe déjà enregistré dans ce volume.

La configuration réutilise les adaptateurs locaux existants : ils ne remplacent pas une intégration G1/G4. Le relais local actuel utilise des contextes de démonstration distincts pour le médecin et la réception ; la continuité d'un dossier entre ces deux espaces doit encore être harmonisée avant de la présenter comme un parcours intégré validé.

Pour arrêter les conteneurs en conservant les données MySQL :

```powershell
docker compose --env-file g5.env.local -f docker-compose.g5-local.yml down
```

Pour voir une erreur précise, utilisez `docker compose --env-file g5.env.local -f docker-compose.g5-local.yml logs portal`, ou remplacez `portal` par `discharge`, `scribe` ou `mysql`.
