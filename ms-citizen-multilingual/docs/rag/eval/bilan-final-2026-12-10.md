# Bilan final — sujets 8 et 9, couverture et vérification

Date : 2026-12-10
Périmètre : `ms-citizen-multilingual`, branche locale `Infra-multilingual-citizen-layer`
Statut : modifications locales, non commitées. Le porteur exécute les écritures git.

## Ce qui est livré

### Sujet 8 — contacts et urgences, vérifié et indexé

Les cinq versions (`DOC-08-FR-v1`, `-AR`, `-DARIJA-AR`, `-DARIJA-LATIN`,
`-ZGH`) publiées le 10 décembre 2026 donnent les numéros présents sur des
sources officielles citées dans le document :

- 15, SAMU et pompiers ;
- 19, police secours en ville ;
- 177, gendarmerie royale hors agglomération ;
- 0801 000 180, centre antipoison et de pharmacovigilance, 24 h/24 et 7 j/7 ;
- 022 25 25 25, coordination nationale du SAMU.

Sources : `sante.gov.ma/urgences` (consultée le 10 décembre 2026), page
« Maroc – Contacts utiles » de France Diplomatie (mise à jour le 18 novembre
2026) et communiqué du Centre antipoison et de pharmacovigilance sur
`sante.gov.ma`. Aucun numéro absent de ces sources (150, 190) n'est publié. Le
document rappelle qu'un numéro peut changer et que, en cas de doute, il faut
appeler le 15. En urgence, l'assistant ne donne ni conseil médical ni évaluation
de gravité : il renvoie vers les secours.

### Sujet 9 — intégration d'une pharmacie privée

Les cinq versions (`DOC-09-FR-v1`, `-AR`, `-DARIJA-AR`, `-DARIJA-LATIN`,
`-ZGH`) documentent le parcours livré par le développement 2 : bouton « Je suis
pharmacien, je veux intégrer ma pharmacie », trois groupes de champs
(demandeur, pharmacie privée, pharmacien responsable), justificatif facultatif
de 5 Mo, consentement obligatoire, puis réponse 202 avec identifiant externe
idempotent et trois états (reçue, en attente de validation Sentinel, à
retransmettre). La demande ne crée ni compte citoyen ni compte pharmacien et ne
publie rien avant validation par Pharmacy Sentinel. Le catalogue
régions/provinces/communes est une démonstration.

Ce sujet comble le trou identifié lors de l'audit : le formulaire existait dans
le code mais n'était documenté nulle part, donc l'assistant ne pouvait pas en
parler.

### Code de compréhension et de réponse

- Deux concepts ajoutés dans `app/ai/understanding.py` : `emergency` et
  `integration`, avec leurs termes canoniques dans les quatre langues et deux
  branches d'intention placées avant `pharmacies` (un numéro du SAMU n'est pas
  une recherche de pharmacie).
- `app/ai/service.py` : documents autorisés par intention
  (`_EMERGENCY_DOCUMENTS`, `_INTEGRATION_DOCUMENTS`) et recherche restreinte
  sans repli (`_search_documents`). Une réponse urgence ou intégration ne cite
  que sa propre fiche : aucun passage d'alertes ou de la page de démonstration
  ne peut se retrouver à côté d'un numéro de téléphone ou d'un formulaire.
  En darija, la recherche restreinte garde l'écriture de la question.
- La copie arabe de la clarification « lire ou s'abonner ? » est désormais
  reconnue quand le client ne stocke pas l'état en attente : le suivi « نعم »
  reçoit la réponse combinée au lieu d'un passage choisi au hasard.
- La formulation « Quelles fonctionnalités propose le portail ? » est reconnue
  comme une question de présentation.

### Manifeste et index

`docs/rag/knowledge-manifest.json` compte 26 sources indexées. Les cinq fiches
du sujet 8 passent de `INCOMPLETE`/`ingest: false` à `APPROVED_CANDIDATE` /
`ingest: true` ; les cinq fiches du sujet 9 sont ajoutées. La provenance reste
`native-validated` pour le français et `ai-assisted` pour les traductions,
dont la relecture native reste à faire.

### Tests et mesures

- Suite complète : **217 tests passés** (contre 184 au bilan de la phase 7).
- `tests/test_conversation.py` : 70 tests, dont la vérification que les neuf
  sujets sont indexés avec des chunks, cinq cas urgence et cinq cas intégration
  dans les variantes fr/ar/darija-ar/darija-latin/zgh, deux cas antipoison
  ciblés et un cas négatif (une recherche de pharmacie n'est pas une demande
  d'intégration).
- Build frontend : `tsc -b && vite build` vert, 76 modules, 5,15 s.
- Nouveau corpus `docs/rag/eval/assistant_utterances_emergency.jsonl`
  (12 cas, synthétiques) : **12/12** en compréhension, détails, récupération,
  fidélité, langue et écriture, avec le repli local.

### Non-régression sur les corpus existants

Mesures in-process, embeddings de repli déterministes, fournisseur
`local-fallback`.

| Corpus | Compréhension | Détails | Récup. stricte | Récup. toute version | Fidélité | Clarif. | Langue | Écriture |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Principal (66) | 65/66 | 65/66 | 64/66 | 65/66 | 65/66 | 66/66 | 65/66 | 66/66 |
| Réserve (33) | 31/33 | 33/33 | 31/33 | 31/33 | 31/33 | 33/33 | 33/33 | 33/33 |
| Urgence/intégration (12) | 12/12 | 12/12 | 12/12 | 12/12 | 12/12 | 12/12 | 12/12 | 12/12 |

Les échecs des corpus principal et réserve sont exactement ceux de la phase 7
(`eval-phase7-e2e.json`, `eval-phase7-holdout.json`) : aucun écart nouveau dû
aux sujets 8 et 9. Fichiers : `eval-main-local-after-doc09.json`,
`eval-holdout-local-after-doc09.json`, `eval-emergency-local.json`.

## Écarts connus, inchangés

1. **u065, H06, H07 — réponse « données en direct ».** Ces questions demandent
   s'il existe une alerte maintenant ; l'assistant explique qu'il ne reçoit pas
   de flux direct et qu'une page vide ne prouve pas l'absence d'alerte. Le
   corpus attend « answer », l'évaluateur compte « refuse ». Comportement
   honnête voulu, documenté en DOC-03.
2. **u026 — détail « conversation » manquant.** La bonne fiche est citée, mais
   la sélection extractive préfère une phrase générique. Limite connue depuis la
   phase 7.
3. **u040 — « la » ambigu** entre français et darija.
4. **u042 — version de fiche différente** en darija : la mesure « toute
   version » passe, la stricte non.

## Limites restantes

1. Relecture native des traductions (arabe, darija arabe, darija latine,
   tifinagh) : non faite. L'amazighe reste prioritaire.
2. Les variétés tarifit, tamazight du Moyen Atlas, tachelhit et hassanya ne sont
   pas couvertes par les documents actuels.
3. Pharmacy Sentinel n'est pas branché pour les alertes, et les demandes
   d'intégration ne sont pas encore validées par Sentinel : le portail les
   stocke et les relaie, sans publier la pharmacie.
4. La qualité des réponses produites par Groq n'est pas mesurée dans cette
   session (aucune clé réelle utilisée). Le repli local et l'absorption d'une
   panne Groq sont, eux, vérifiés.
5. Les numéros d'urgence doivent être revérifiés avant toute diffusion large :
   les sources officielles peuvent changer.
6. La réindexation PostgreSQL n'est pas refaite ici : les mesures utilisent le
   store mémoire. Les commandes de réindexation sont inchangées
   (`scripts/reindex.py` avec `DATABASE_URL`).

## Reproduire

```bash
# suite complète
EMBEDDING_PROVIDER=hashing DATABASE_URL="" AI_PROVIDER=local-fallback GROQ_API_KEY= \
  .venv/Scripts/python.exe -m pytest -q

# corpus urgence et intégration
EMBEDDING_PROVIDER=hashing DATABASE_URL="" AI_PROVIDER=local-fallback GROQ_API_KEY= \
  .venv/Scripts/python.exe scripts/evaluate_utterances.py \
  --corpus docs/rag/eval/assistant_utterances_emergency.jsonl --label emergency-local

# non-régression
EMBEDDING_PROVIDER=hashing DATABASE_URL="" AI_PROVIDER=local-fallback GROQ_API_KEY= \
  .venv/Scripts/python.exe scripts/evaluate_utterances.py --label main-local-after-doc09
EMBEDDING_PROVIDER=hashing DATABASE_URL="" AI_PROVIDER=local-fallback GROQ_API_KEY= \
  .venv/Scripts/python.exe scripts/evaluate_utterances.py \
  --corpus docs/rag/eval/assistant_utterances_holdout.jsonl --label holdout-local-after-doc09

# frontend
cd frontend && npm run build
```

## Livraison

Tout est dans le répertoire de travail, aucun fichier journal non suivi n'est
indexé. Côté GitHub, la seule action restante est de passer la PR #6 de
« Draft » à « Ready for review » ; le prochain push met la PR à jour.
