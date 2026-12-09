# Interface Smart Hospital Discharge

Le module est intégré au portail professionnel existant de P1/P2 dans `ms-health-data-exchange/p1-portal`, en HTML, CSS et JavaScript sans nouveau framework ni dépendance. `g1-portal-ui` est le portail G1 distinct. Le portail P1 ne disposait pas du layout latéral des maquettes ; la vue ajoute une sidebar et réutilise l'élément d'en-tête du portail avec un contenu adapté pendant l'affichage de la sortie. L'en-tête est remis à sa place au retour ; Patients et Partage reviennent aux fonctions existantes lorsque le portail est connecté.

## Fichiers et coordination P1

- `src/main/resources/static/discharge/discharge-api.js` : adaptateur HTTP et fixtures en mémoire.
- `src/main/resources/static/discharge/discharge-ui.js` : layout, liste, filtres, détail, sélection de séjour et bouton réutilisable.
- `src/main/resources/static/discharge/discharge.css` : styles préfixés `d-` et contenus dans `#discharge-root`.
- `src/test/discharge/` : tests Node et serveur d'aperçu statique local.

Les fichiers communs `index.html` et `app.js` intègrent la navigation et transmettent le contexte du portail. L'aperçu P3 exige une origine loopback et soit le serveur statique de démonstration, soit le portail Spring en mode d'authentification local. Ces changements sont à coordonner avec P1.

## Démarrage et routes

Pour le parcours P3 local sans portail Spring, démarrer le backend H2 avec le profil `local`, puis dans un second terminal :

```powershell
cd ms-health-data-exchange/p1-portal
node src/test/discharge/static-demo-server.js
```

Ouvrir `http://127.0.0.1:4173/?dischargeMode=local`. Le serveur est lié à `127.0.0.1` et fournit uniquement les fichiers et un indicateur d'aperçu. Le navigateur appelle réellement `http://localhost:8014/api/v1/discharge/**` avec le rôle et l'établissement locaux ; l'identité `TEST-INPE-001` est fournie et autorisée uniquement par le filtre du profil local du backend. Aucun service G1 ni MySQL n'est nécessaire. Le serveur statique ne fournit pas l'authentification P1/P2.

Sur le portail local, `?dischargeMode=mock#/doctor/discharges` conserve l'aperçu fictif en mémoire ; `?dischargeMode=local` utilise le backend Discharge sous son propre profil `local`. Ces modes ne constituent pas une session réelle. Ne pas utiliser de données réelles.

Sans `dischargeMode=mock`, le mode API est sélectionné : le portail conserve son authentification et le client HTTP commun appelle les chemins relatifs `/api/v1/discharge`. Aucun repli automatique vers les fixtures n'est effectué. L'exécution réelle exige une origine ou un proxy commun dirigeant ces chemins vers le Gateway/service, le service Discharge et sa base disponibles, et un JWT G1 valide avec les claims attendus. Le login fictif propre à P1 ne constitue pas un JWT G1 compatible avec Discharge. Le routage et l'authentification communs restent à coordonner ; ils ne sont pas modifiés ici. Le sélecteur réel des séjours n'est pas encore disponible et n'est pas remplacé par des données fictives en mode API.

La liste utilise `/api/v1/discharge/my/tracking` : recherche, filtres, statistiques et pagination sont calculés côté backend pour le médecin et son établissement. Les noms et services dépendent du DPI ; le détail utilise la checklist et les métadonnées administratives. Voir [API_REFERENCE.md](API_REFERENCE.md) pour les routes et limites. Les délégations et contrats G1/G4 restent à confirmer.

## Intégration par P1

Le composant DOM réutilisable `window.G5Discharge.createPrepareButton(encounterId, context)` retourne un élément à insérer dans la page P1. `context` doit être le même contexte de portail transmis à `open` : `{user, hospitalId, hospitalName, request, logout, openPatients, openExchange}`. Le bouton transmet uniquement l'identifiant du séjour, désactive les clics pendant la requête et affiche les erreurs ; il ouvre le détail après succès. P1 décidera où le monter après coordination ; aucune de ses pages patient n'a été modifiée ici.

## Vérification

L'aperçu statique seul ne fournit ni backend ni données médicales ; `dischargeMode=local` nécessite le backend H2 local. Les tests isolés ne valident ni les droits G1 réels ni les requêtes MySQL. Les contrats DPI et la publication clinique réelle restent à confirmer.
