# Supervision : ce que S3 (ms-macert-soc) expose au Hub

Réponse de G4 · S3 à la demande du Groupe 3 (« Supervision : `GET /stats` »).

- **Source** : `macert`
- **Route** : `GET /api/v1/macert/stats` (JWT de service G1, scope `stats.read`)
- **Exemple de réponse** : [`g4-ms-macert-soc-supervision-stats.json`](g4-ms-macert-soc-supervision-stats.json)

Tous les éléments sont des **comptages agrégés**. Ils ne contiennent ni nom, ni INS, ni numéro d'incident, ni établissement.

| `code` | `libelle` | `affichage` | Calcul |
|---|---|---|---|
| `incidents_ouverts` | Incidents en cours | `kpi` | Incidents dont le statut n'est ni `CLOS` ni `FAUSSE_ALERTE`, au moment de l'appel. |
| `incidents_ouverts_par_statut` | Incidents en cours par étape | `tableau` | Les mêmes incidents, comptés par statut (`DECLARE`, `QUALIFIE`, `EN_TRAITEMENT`, `EN_ATTENTE_CONFIRMATION`). |
| `incidents_declares_30j_par_gravite` | Incidents déclarés sur 30 jours, par gravité | `barres` | Incidents dont la date de déclaration est dans les 30 derniers jours, comptés par gravité retenue. |
| `incidents_declares_30j_par_type` | Incidents déclarés sur 30 jours, par type | `barres` | Les mêmes incidents, comptés par type (9 types du contrat). |
| `incidents_declares_par_mois` | Incidents déclarés par mois | `courbe` | Incidents déclarés par mois civil (UTC), sur les 6 derniers mois complets. |
| `qualification_dans_delai_30j_pct` | Qualifications dans le délai (loi 05-20), 30 jours | `kpi` | Part des incidents qualifiés sur 30 jours qui l'ont été dans le délai (4 h, ou 30 min s'il est critique). |
| `delai_moyen_qualification_30j_min` | Délai moyen de qualification, 30 jours | `kpi` | Moyenne, en minutes, entre la déclaration et la qualification, sur les incidents qualifiés sur 30 jours. |
| `qualifications_en_retard` | Incidents non qualifiés hors délai | `kpi` | Incidents encore `DECLARE` dont le délai de qualification est dépassé. |
| `fausses_alertes_30j_pct` | Part de fausses alertes, 30 jours | `kpi` | Part des incidents déclarés sur 30 jours classés `FAUSSE_ALERTE`. |
| `evenements_recus_24h_par_source` | Alertes reçues des services sur 24 h | `barres` | Événements de sécurité reçus sur `POST /evenements` dans les 24 dernières heures, par service émetteur. |
| `recommandations_par_statut` | Recommandations envoyées aux services | `tableau` | Recommandations `A_FAIRE` et `BLOQUEE` en cours, et `CONFIRMEE` sur 30 jours. |
| `recertifications_ia_demandees_30j` | Re-certifications IA demandées à S2, 30 jours | `kpi` | Notifications M2 envoyées à `ms-certification-dm-ia` sur 30 jours. |
