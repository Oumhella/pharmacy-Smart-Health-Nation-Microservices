# Checklist médicale — étape 11

`DischargeChecklistService.evaluate(id)` calcule une vue sans modifier les étapes ou créer d'événement. Il vérifie l'identité médecin, l'établissement et le médecin du workflow, puis le séjour G4 associé et les quatre étapes. Il lit le stockage temporaire et réutilise les règles de complétion des trois services documentaires ; il ne renvoie aucun contenu clinique. Le verrou du workflow synchronise l'évaluation locale avec les écritures documentaires. La validation médicale réévalue ces conditions sous verrou.

## Contrats

`GET /api/v1/discharge/{id}/checklist` répond 200 même si la préparation est incomplète ou une dépendance indisponible ; le détail figure dans `prerequisites` et `blockingReasons`. L'authentification manquante donne 401, l'accès interdit 403, le workflow absent 404. Chaque prérequis contient son type, libellé, statut persistant, résultat (`SATISFIED`, `PENDING`, `MISSING`, `INCONSISTENT`, `UNAVAILABLE`), indicateur `satisfied`, raison, indication `editable` et présence de brouillon lorsqu'elle est vérifiable. La réponse comprend également `dischargeId`, `workflowStatus`, `progressPercentage`, `totalSteps`, `satisfiedSteps`, `readyForMedicalDecision`, `blocked` et `checkedAt`.

Exemple de structure, abrégée :

```json
{"dischargeId":4,"workflowStatus":"PREPARING","progressPercentage":75,"totalSteps":4,"satisfiedSteps":3,"readyForMedicalDecision":true,"blocked":false,"prerequisites":[{"stepType":"MEDICAL_DECISION","label":"Décision médicale","stepStatus":"PENDING","result":"PENDING","satisfied":false,"reason":"À préparer.","editable":false,"draftExists":null}],"blockingReasons":[],"checkedAt":"2026-12-06T12:00:00Z"}
```

La réponse complète comprend toujours les quatre prérequis. Chaque statut `COMPLETED` compte pour 25 %, ainsi que `PRESCRIPTION=NOT_APPLICABLE`. Une étape manquante, dupliquée ou avec un statut non autorisé rend le pourcentage indéterminé. Le pourcentage est un calcul sur les statuts, pas une preuve que les documents sont disponibles. `readyForMedicalDecision` exige les trois documents vérifiés, un séjour admissible et un workflow encore modifiable ; la décision médicale en attente n'est pas exigée. Aucun transfert ou validation finale n'a lieu.

Depuis l'étape 12, la validation finale locale réutilise cette évaluation sous le verrou du workflow ; voir [DISCHARGE_MEDICAL_VALIDATION.md](DISCHARGE_MEDICAL_VALIDATION.md). La consultation de la checklist elle-même ne valide toujours rien.

Une étape normalement en attente génère une raison `REPORT_INCOMPLETE`, `PRESCRIPTION_INCOMPLETE` ou `INSTRUCTIONS_INCOMPLETE`, mais ne rend pas le dossier `blocked`. Un blocage réel correspond à une incohérence, une étape ou un document terminé manquant, une dépendance non vérifiable ou un séjour inadmissible : codes possibles `STEP_STRUCTURE_INVALID`, `STEP_METADATA_INCONSISTENT`, `WORKFLOW_STATUS_INCONSISTENT`, `DECISION_INCONSISTENT`, `REQUIRED_DOCUMENT_MISSING`, `DOCUMENT_INCONSISTENT`, `DOCUMENT_STORAGE_UNAVAILABLE`, `ENCOUNTER_INCONSISTENT`, `ENCOUNTER_NOT_FOUND`, `ENCOUNTER_NOT_ACTIVE`, `ENCOUNTER_NOT_ELIGIBLE`, `G4_UNAVAILABLE`, `G4_CONTEXT_UNAVAILABLE`. `WORKFLOW_NOT_EDITABLE` indique un dossier qui ne peut plus être préparé, sans le classer automatiquement comme anomalie. La règle de séjour actif ne s'applique qu'aux dossiers modifiables. Pour les consignes déjà complétées, la date de suivi est évaluée à la date de complétion, afin qu'une date écoulée ne rende pas rétroactivement invalide un document déjà vérifié.

`GET /api/v1/discharge/my/summary?page=0&size=20` fournit une page avec synthèse calculée sur les étapes seules ; `verificationComplete=false` et `blocked=null` signifient que le blocage approfondi n'est pas vérifié. L'interface utilise désormais `/my/tracking`, qui évalue la checklist sur les dossiers filtrés avant de calculer les statistiques et la pagination. Le mode `mock` reste fictif.

## Limites et tests

Les documents locaux disparaissent au redémarrage ; les statuts H2 disparaissent également avec le profil local. Aucun stockage G4 réel n'est intégré ; si un document ne peut être vérifié, l'éligibilité est refusée. Les contrats G1/G4, les délégations médicales, la concurrence entre instances et MySQL restent à confirmer. La checklist ne remplace pas le jugement clinique.

Pour les démarrages et contraintes actuels, voir [README.md](README.md), [DISCHARGE_FRONTEND.md](DISCHARGE_FRONTEND.md) et [SECURITE_G1.md](SECURITE_G1.md). L'aperçu P3 statique appelle le backend H2 local, démarré séparément.

Les anciens résultats de tests de l'étape 11 sont historiques ; ils ne valident pas l'état actuel, un refus G1 réel, une panne G4 réseau ou la concurrence multi-instance.
