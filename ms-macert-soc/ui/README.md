# Front de S3 (maCERT-Santé & SOC)

Interface web du service **S3 · `ms-macert-soc`** (groupe G4), en React + Vite. Il suit le contrat
[`doc/g4-ms-macert-soc-integration.md`](../../doc/g4-ms-macert-soc-integration.md) **v2.4** et
[`doc/payloads/g4-ms-macert-soc.json`](../../doc/payloads/g4-ms-macert-soc.json) :

- mêmes valeurs ;
- mêmes règles ;
- mêmes champs JSON ;
- mêmes endpoints.

Deux modes :
- **mode réel** (`npm run dev:reel`, `npm run build:reel`, image Docker) : branché sur S3 et la connexion G1 ;
- **mode maquette** (`npm run dev`) : données simulées, sans backend, pour montrer les écrans.

## Lancer

```bash
cd ms-macert-soc/ui
npm install
npm run dev        # http://localhost:5176
npm test           # 47 tests : règles du contrat, parcours de tous les écrans, mode réel
npm run build
```

Aucun backend n'est nécessaire : les données sont simulées (`src/data.ts`) et les dates sont calculées à
partir de l'heure courante, si bien que les comptes à rebours sont réels.

## Comptes de démonstration

| Compte | `roles` | Espace S3 |
|---|---|---|
| Salma Benali (uid 2210) | `ANALYSTE_CERT` | Analyste CERT : tableau de bord SOC, file, poste de l'incident, alertes, suivi des recommandations, indicateurs |
| Omar Chraibi (uid 2215) | `ANALYSTE_CERT` | Second analyste : sert à montrer l'assignation à un collègue |
| Youssef Idrissi (uid 1187) | `DECLARANT_HOPITAL`, établissements CHU_TETOUAN et CHU_FES | RSSI : déclaration, suivi, messages, recommandations reçues, indicateurs de son établissement |
| Karim Alaoui (uid 2047) | `AGENT_AGENCE` + référent enregistré dans S3 | Référent G1 · ms-identite-ins |
| Imane Tazi (uid 3120) | `AGENT_AGENCE` + référente enregistrée dans S3 | Référente G2 · ms-citizen-multilingual |
| Nadia El Mansouri (uid 1001) | `SUPER_ADMIN` | Administration : référents, sources, supervision M2 (lecture seule), indicateurs |

On change de compte avec la liste « Démo : compte » en haut (mode maquette seulement).

## Couverture du service

| Fonction (§3.1) | Où la voir |
|---|---|
| F1 Déclarer | RSSI › Déclarer un incident (4 étapes, pièces jointes, IA du registre S1) |
| F2 Alertes des services | Analyste › Alertes entrantes, « Simuler une alerte », onglet Alertes regroupées (rattacher, détacher) |
| F3 Consulter | RSSI › Mes incidents (son établissement) ; Analyste › File des incidents (tout, paginé) |
| F4 Qualifier | Poste de l'incident › Qualifier (4 h, ou 30 min si critique) |
| F5 Retards | Comptes à rebours, compteur « Hors délai », notifications, « qualifié en … (hors délai) » |
| F6 M2 vers S2 | Onglet Notification M2 (10 tentatives, S2 indisponible, relance, décision de S2) ; Admin › Supervision M2 |
| F7 Enquête M4 | Onglet Enquête M4 (motif, ≤ 31 jours, 1 000 accès, « aucun accès », 504) |
| F8 Recommander | Onglet Recommandations ; Référent › Mes recommandations ; RSSI › Recommandations reçues |
| F9 Échanger | Onglet Messages (analyste) et suivi de l'incident (RSSI) |
| F10 Fausse alerte | Poste de l'incident › Classer fausse alerte |
| F11 Clôturer | Poste de l'incident › Clôturer (retour d'expérience, CNDP, maCERT national) |
| F12 Indicateurs | Analyste et admin : national + rapport PDF ; RSSI : son établissement seulement |
| Assignation | File › « Assigner les non assignés » ; poste › « Assigner à un autre analyste » (`analyste_uid`) |
| Erreurs de l'API (§8.4, §15) | Mode réel : page d'erreur avec « Réessayer », fenêtre d'erreur sur une action (saisie conservée), retour à la connexion si la session expire |
| Pagination (§8.3) | File, Mes incidents, Alertes entrantes, Suivi des recommandations, résultats M4 |

## Organisation du code

| Fichier | Rôle | Réutilisable dans le vrai front |
|---|---|---|
| `src/domain.ts` | Listes de valeurs (§18), délais, machine d'états (§9.7), conditions M2, rôles | Tel quel |
| `src/api.ts` | Types d'échange (snake_case, identiques au JSON) | Tel quel |
| `src/data.ts` | Données de démonstration au format de l'API (8 incidents en cours + 24 incidents terminés sur 3 mois) | À remplacer par les appels API |
| `src/store.tsx` | État et actions ; **une fonction par endpoint**, commentée avec sa route | Remplacer le corps par `fetch` |
| `src/ui.tsx`, `src/layout.tsx` | Design system et coque | Tel quel |
| `src/pages/*`, `src/modales.tsx` | Écrans par espace | Tel quel |

## Mode réel (branché sur S3)

Les mêmes écrans fonctionnent sur le vrai service avec `VITE_MODE_API=reel` (fichier `.env.reel`).

```bash
npm run dev:reel      # http://localhost:5176, /api/v1/macert et /oauth2/token|revoke redirigés vers la gateway :8080
npm run build:reel    # front définitif dans dist/
```

| Fichier | Rôle |
|---|---|
| `src/client/config.ts` | URL de l'API et de G1, client public, rafraîchissement du SOC (10 s) |
| `src/client/auth.ts` | Connexion G1 : Authorization Code + PKCE S256, `state` vérifié, jeton rafraîchi et révoqué à la déconnexion (sessionStorage) |
| `src/client/http.ts` | `Authorization: Bearer`, `X-Correlation-ID`, `Idempotency-Key` sur chaque POST (conservée si l'appel est rejoué après un 401), erreurs du §15, pagination |
| `src/client/conversion.ts` | Réponses de S3 → types des écrans ; uid remplacés par les noms (`GET /analystes`) |
| `src/storeReel.tsx` | Même interface que la maquette : chaque action appelle son endpoint, puis relit l'incident |

Ce que le mode réel change à l'écran :
- le profil vient de `GET /moi` (rôles, établissement actif, services dont le compte est référent) ;
- les contrôles de démonstration (choix du compte, réponses simulées, scénario M4, alerte simulée) sont masqués ;
- le tableau de bord SOC se relit toutes les 10 s et propose « Actualiser maintenant » ;
- pièces jointes et rapport PDF sont téléchargés depuis S3.

Prérequis côté G1 (à demander au groupe 1) :
- un client public `macert-soc` (sans secret, PKCE obligatoire) ;
- l'URL de retour exacte `http://localhost:5176/auth/callback` ;
- l'origine `http://localhost:5176` autorisée par le CORS de la gateway.

## Déploiement (Proxmox, Docker)

Le `Dockerfile` construit le front en mode réel (`npm run build:reel`) puis le sert avec nginx. nginx relaie `/api/v1/macert/**`, `/oauth2/token` et `/oauth2/revoke` vers la gateway G1 : même origine, donc aucun CORS à régler.

```bash
docker build -t macert-soc-front .
docker run -d --name macert-soc-front -p 5176:80 -e GATEWAY_URL=http://192.168.1.10:8080 macert-soc-front
```

| Réglage | Quand | Défaut |
|---|---|---|
| `VITE_G1_AUTHORIZE_URL` (`--build-arg`) | Construction | `http://192.168.1.10:8080/oauth2/authorize` |
| `VITE_G1_REDIRECT_URI` (`--build-arg`) | Construction | `http://192.168.1.14:5176/auth/callback` |
| `VITE_G1_CLIENT_ID` (`--build-arg`) | Construction | `macert-soc` |
| `GATEWAY_URL` (`-e`) | Démarrage | `http://192.168.1.10:8080` |

L’URL de retour doit être déclarée **à l’identique** chez G1, sur le client `macert-soc` (`MACERT_FRONT_REDIRECT_URIS`), sinon la connexion est refusée.

## Écarts corrigés par rapport à la première maquette

- **Appartenance des services**
  - `ms-pharmacy-sentinel` est en **G2** et `ms-mdp-clinique` en **G4 (S4)** ; la première maquette avait G4 et G3.
- **Porte commune**
  - Regroupement : même compte **ou** même cible identifiée, fenêtre de **2 h** (au lieu de 20 min).
  - Aucune alerte « non rattachée » : S3 crée toujours un incident ou regroupe.
- **Machine d'états**
  - Seul un incident « Déclaré » peut être qualifié ou classé fausse alerte.
  - Clôture impossible tant qu'une recommandation est `A_FAIRE` ou `BLOQUEE`.
  - « En attente de confirmation » est atteint quand les recommandations sont **envoyées**, pas confirmées.
- **Listes de valeurs**
  - Les 9 types d'incident du §18.3, dont `FAUSSE_ALERTE_PUBLIQUE`.
  - Statuts de recommandation `A_FAIRE`, `CONFIRMEE`, `BLOQUEE`, `ANNULEE` ; « En retard » est calculé.
- **Recommandations**
  - Destinataire **service d'un groupe** ou **établissement** (RSSI).
  - Échéance par défaut selon la gravité (2 h, 24 h, 3 j, 7 j).
  - L'analyste peut les modifier ou les annuler.
- **M2**
  - États `EN_ATTENTE`, `ENVOYE`, `ACQUITTE`, `ECHEC` et `NON_APPLICABLE`.
  - Planning de 10 tentatives et bouton de relance.
  - Décision de S2 (`EN_EXAMEN`, `MAINTENU`, `SUSPENDU`, `RETIRE`).
- **M4**
  - Compte, période ≤ 31 jours et motif obligatoires ; 1 000 accès maximum ; cas « aucun accès » et 504.
  - Résultats paginés, joints comme preuve.
- **Connexion et rôles**
  - Connexion déléguée à G1 (PKCE) ; l'établissement actif est demandé à G1 par le paramètre `etablissement_id` (claim `etablissement_actif`), le choix étant proposé par S3 quand le RSSI a plusieurs établissements.
  - Le référent est reconnu par son `uid` enregistré dans S3.
- **Administration**
  - Référents et sources autorisées (D8, §12.2).
  - Référentiels en lecture seule ; plus de « fiches réflexes » ni de délais modifiables.
- **Bugs**
  - La page « Design system » plantait.
  - Une nouvelle déclaration démarrait à l'étape 4.
  - La gravité estimée était figée.
  - Les détails d'incident étaient codés en dur.
  - Il y avait des doublons de clés React.
  - Le tableau de bord SOC était illisible en mode sombre.
- **Accessibilité**
  - Lignes de tableau activables au clavier.
  - Tris avec `aria-sort`.
  - Modales avec focus piégé et Échap.
  - Groupes de boutons radio annoncés aux lecteurs d'écran.
- **Endpoints ajoutés au contrat v2.2**
  - Pièces jointes.
  - Rattachement et détachement d'alertes.
  - Rapport PDF.
  - `GET /recommandations` ouvert à l'analyste.
