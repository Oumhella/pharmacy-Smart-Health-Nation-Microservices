"""Point d'entrée FastAPI du microservice ms-ia-complications (M5)."""

from __future__ import annotations

import os
from pathlib import Path

import pandas as pd
from fastapi import Depends, FastAPI, HTTPException, status

from app.explainer import expliquer_prediction
from app.registry import DEFAULT_MODELS_DIR, ModelNotFoundError, ModelRegistry
from app.schemas import (
    HealthResponse,
    ModelsListResponse,
    PredictRequest,
    PredictResponse,
    TrainRequest,
    TrainResponse,
)
from app.trainer import entrainer_modele


def get_registry() -> ModelRegistry:
    """Fournit l'instance du registre de modèles (surchargeable en test)."""
    models_dir = Path(os.getenv("MODELS_DIR", str(DEFAULT_MODELS_DIR)))
    return ModelRegistry(models_dir=models_dir)


app = FastAPI(
    title="ms-ia-complications",
    description=(
        "Microservice G3 — Prédiction du risque de complication clinique chez le patient "
        "diabétique, gestion des versions de modèles et explicabilité des facteurs."
    ),
    version="1.0.0",
    docs_url="/docs",
    openapi_url="/openapi.json",
)


@app.get("/health", response_model=HealthResponse, tags=["Supervision"])
def health(registry: ModelRegistry = Depends(get_registry)) -> HealthResponse:
    """Vérifie l'état du service et la disponibilité d'un modèle actif."""
    modeles = registry.list_models()
    return HealthResponse(
        status="UP",
        modele_actif=registry.get_active_version(),
        details={"nb_modeles_disponibles": len(modeles)},
    )


@app.get("/models", response_model=ModelsListResponse, tags=["Modèles"])
def list_models(registry: ModelRegistry = Depends(get_registry)) -> ModelsListResponse:
    """Liste toutes les versions de modèles disponibles et indique le modèle actif."""
    modeles = registry.list_models()
    return ModelsListResponse(
        modele_actif=registry.get_active_version(),
        total=len(modeles),
        modeles=modeles,
    )


@app.post(
    "/models/train",
    response_model=TrainResponse,
    status_code=status.HTTP_201_CREATED,
    tags=["Modèles"],
)
def train_model(
    requete: TrainRequest,
    registry: ModelRegistry = Depends(get_registry),
) -> TrainResponse:
    """Lance un entraînement depuis le pipeline M2 et enregistre une nouvelle version."""
    try:
        info = entrainer_modele(requete, registry)
    except FileNotFoundError as exc:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=str(exc),
        ) from exc
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail=str(exc),
        ) from exc
    return TrainResponse(modele=info)


def _niveau_risque(probabilite: float, seuil: float) -> str:
    if probabilite >= seuil:
        return "ELEVE"
    if probabilite >= seuil * 0.6:
        return "MODERE"
    return "FAIBLE"


@app.post("/predict", response_model=PredictResponse, tags=["Prédiction"])
async def predict(
    requete: PredictRequest,
    registry: ModelRegistry = Depends(get_registry),
) -> PredictResponse:
    """Prédit le risque de complication d'un patient à partir de ses variables cliniques."""
    try:
        charge = registry.load_model(requete.version_modele)
    except ModelNotFoundError as exc:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=str(exc),
        ) from exc

    colonnes_modele = set(charge.preparateur.colonnes_ or [])
    colonnes_autorisees = colonnes_modele | set(charge.preparateur.retirees_)
    inconnues = sorted(set(requete.features.keys()) - colonnes_autorisees)
    if inconnues:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail=f"Variables cliniques inconnues : {', '.join(inconnues)}",
        )

    if not any(cle in colonnes_modele for cle in requete.features):
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="Au moins une variable utilisée par le modèle doit être fournie.",
        )

    X_brut = pd.DataFrame([requete.features])
    X_pret = charge.preparateur.transform(X_brut)
    proba = float(charge.model.predict_proba(X_pret)[0, 1])

    seuil = float(charge.metadata.get("seuil", 0.35))
    cible = str(charge.metadata.get("cible", "cible_simulee"))
    facteurs = expliquer_prediction(
        charge.model,
        X_pret,
        requete.features,
        metadata=charge.metadata,
        probabilite_predite=proba,
        top_k=5,
    )

    avertissement = (
        "Modèle entraîné sur cible_simulee (démonstration uniquement, résultat non clinique)."
        if cible == "cible_simulee"
        else None
    )

    return PredictResponse(
        patient_id=requete.patient_id,
        version_modele=charge.version,
        cible=cible,
        probabilite_complication=round(proba, 6),
        risque_eleve=(proba >= seuil),
        niveau_risque=_niveau_risque(proba, seuil),
        seuil_decision=seuil,
        facteurs_explicatifs=facteurs,
        avertissement=avertissement,
    )
