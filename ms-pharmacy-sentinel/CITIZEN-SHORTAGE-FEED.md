# Flux de candidates d’alertes de rupture vers le portail citoyen

## Ce qui existe déjà

Pharmacy Sentinel suit les signalements manuels et automatiques (`LOW_STOCK` et
`OUT_OF_STOCK`). Les signalements automatiques sont recalculés quand le stock ou
son seuil est modifié; zéro signifie rupture, et une quantité positive
inférieure ou égale au seuil signifie stock faible. Cela mesure le stock saisi
dans Sentinel; aucune synchronisation avec les logiciels de gestion des
officines n’est présumée.

La surveillance calcule un `SHORTAGE_CLUSTER` lorsqu’au moins
`PHARMACY_SURVEILLANCE_SHORTAGE_MIN_OFFICES` officines d’une même région ont un
signalement actif du même médicament dans la fenêtre récente. Le seuil par
défaut est cinq. Un administrateur peut examiner le signal puis l’escalader
depuis `/api/v1/sentinel/surveillance/signals/{id}/escalate`.

Le service citoyen a déjà une route publique
`GET /api/v1/citizen/alerts?language=fr&province_code=...`, mais son adaptateur
Sentinel renvoie actuellement une liste vide pour les alertes. Son modèle
`AlertSummary` représente des alertes déjà localisées et publiées; il ne reçoit
pas encore de données de Sentinel.

## Nouveau contrat côté Sentinel

Le Citizen Layer peut lire les candidats examinés par l’administration :

```http
GET /api/v1/sentinel/pharmacy-integration/shortage-alert-candidates?region_code=CASABLANCA-SETTAT&limit=100
Authorization: Bearer <PHARMACY_INTEGRATION_API_TOKEN>
```

`region_code` est facultatif et `limit` va de 1 à 100. La réponse est une liste
JSON. Exemple :

```json
[
  {
    "alert_id": "2fed6f04-5a44-4e3f-9058-61dcc1838e12",
    "type": "OUT_OF_STOCK_CLUSTER",
    "region_code": "CASABLANCA-SETTAT",
    "medication_system": "urn:example:medications",
    "medication_code": "MED-001",
    "medication_name": "Exemple de dénomination commune internationale",
    "period_start": "2026-12-01",
    "period_end": "2026-12-07",
    "detected_at": "2026-12-08T01:30:00Z"
  }
]
```

L’endpoint utilise le secret serveur-à-serveur déjà partagé pour
`PHARMACY_INTEGRATION_API_TOKEN`. Il ne nécessite pas de changement de scope G1
et ne doit pas être appelé depuis le navigateur.

## Filtrage et confidentialité

- Seuls les clusters de rupture escaladés par l’admin sont retournés; `NEW` et
  `DISMISSED` n’apparaissent pas.
- Chaque résultat doit toujours avoir le minimum configuré d’officines actives
  avec des signalements récents et non résolus de la même catégorie. Le type
  vaut `OUT_OF_STOCK_CLUSTER` si le seuil concerne les ruptures complètes, ou
  `LOW_STOCK_CLUSTER` s’il concerne les stocks faibles. Les candidats expirés
  ou dont le cluster n’existe plus disparaissent du flux.
- Les signalements des secteurs privé et public sont agrégés ensemble. La
  réponse ne révèle ni officine, ni pharmacien, ni secteur, ni nombre précis de
  signalements.
- Seul le nom de la DCI est fourni, avec le code système et le code médicament
  pour éviter toute ambiguïté de référence.

## Ce que le Citizen Layer doit faire

Ce flux est une **candidature examinée**, pas une alerte citoyenne publiée.
L’escalade Sentinel signifie que l’admin a transmis le signal au circuit
d’alerting; elle ne remplace pas la validation éditoriale, la traduction ou la
publication par le Citizen Layer. Celui-ci doit donc :

1. appeler ce endpoint depuis son backend, avec le secret partagé;
2. associer le code de région à ses provinces et à leurs libellés localisés;
3. créer le titre et le message dans la langue demandée (arabe, darija, tamazight
   ou français), en présentant une tension/rupture régionale sans désigner une
   officine;
4. valider et publier l’alerte dans son propre stockage, puis la retourner par
   `GET /api/v1/citizen/alerts`.

Le contrat actuel `AlertSummary` du Citizen Layer ne possède pas de champ
`region_code`; il devra associer la région aux provinces lors de l’ingestion ou
faire évoluer son modèle pour filtrer correctement les alertes régionales.
