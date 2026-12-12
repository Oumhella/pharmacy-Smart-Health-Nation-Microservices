# Supervision Dashboard — `ms-entrepot-omop`

Interface de supervision du super administrateur pour le Health Data Hub (`ms-entrepot-omop`), reprenant le style de `space-selector-ui` :
- **Activité des services** : état des sources (`/supervision/sources`), indicateurs collectés (`/supervision/indicateurs`) et historique (`/supervision/historique`).
- **Health Data Hub** : indicateurs analytiques agrégés (`/supervision/hub`).
- **Qualité des données** : rapports de qualité (`/quality/reports`).
- **Volumes par région** : volumétrie des schémas OMOP (`/stats`).

## Installation

```bash
cd ms-entrepot-omop/supervision-dashboard
npm install
```

## Lancement en développement

Le serveur Vite écoute sur le port **5174** (`strictPort: true`) et proxifie `/supervision/*` vers `http://localhost:8006` (FastAPI `ms-entrepot-omop`) :

```bash
npm run dev
```

Puis ouvrir `http://localhost:5174`.

## Variables d'environnement

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `VITE_API_BASE_URL` | `""` (préfixe relatif `/supervision`) | URL de base de l'API (en dev, le proxy Vite redirige `/supervision`, `/quality` et `/stats` vers `http://localhost:8006`). |
| `VITE_DEMO_MODE` | `false` | Si `true`, désactive tous les appels réseau et sert des données fictives depuis `src/data/demo/` avec un bandeau d'avertissement. |

Lancer en mode démonstration (sans backend) :

```powershell
$env:VITE_DEMO_MODE="true"
npm run dev
```

## Tests et build

```bash
npm test
npm run build
```
