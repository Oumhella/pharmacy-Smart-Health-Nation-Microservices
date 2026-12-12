# ms-ia-complications

| Information | Valeur |
| :--- | :--- |
| Service Name | `ms-ia-complications` |
| Groupe | G3 — Health Data Hub |
| Rôle fonctionnel | Modèle prédictif du risque de complication clinique avec explicabilité des facteurs. |
| IP Proxmox | `192.168.1.13` |
| Port | `8008` |
| Route API Gateway | `/api/v1/complications/**` |

G3 : ajoutez ici l'implémentation du service et exposez sa documentation OpenAPI à `/docs`.

## Structure

```
ms-ia-complications/
├── app/
│   └── features/              # M2 : construction des features
│       ├── colonnes.py        #   noms des tables et colonnes lues par les calculs
│       ├── source_m1.py       #   lecture des CSV de M1 (dataset/output) vers ce format
│       ├── catalogue.py       #   codes LOINC / SNOMED / RxNorm utilisés
│       ├── fenetre.py         #   fenêtre d'observation (règle anti-fuite)
│       ├── demographie.py     #   âge, sexe
│       ├── analyses.py        #   statistiques des analyses, visites
│       ├── medicaments.py     #   classes de traitement, renouvellements, observance (PDC)
│       ├── comorbidites.py    #   antécédents, ancienneté du diabète
│       ├── pipeline.py        #   construire_features() : assemblage, une ligne par patient
│       ├── valeurs_manquantes.py  # préparateur (médianes, indicateurs) appris sur l'entraînement
│       ├── cible_simulee.py   #   cible semi-synthétique (démonstration, résultats non cliniques)
│       └── construire.py      #   python -m app.features.construire -> dataset/output/features.csv
├── tests/                     # pytest, sur données synthétiques
├── docs/features.md           # référence technique des features
└── docs/rapport-m2.md         # compte rendu détaillé du travail de M2
```

Tests : `python -m pip install -r requirements-dev.txt` puis `python -m pytest`.
