from typing import Any

from fastapi import APIRouter, Depends
from pydantic import BaseModel

from .auth import require_current_user
from .config import get_settings

router = APIRouter(prefix="/api/v1/citizen/auth", tags=["authentication"])


class AuthConfigResponse(BaseModel):
    issuer: str
    authorization_url: str
    token_url: str
    jwks_url: str
    client_id: str
    redirect_uri: str
    scope: str
    audience: str


@router.get("/config", response_model=AuthConfigResponse, summary="Return the G1 OIDC client configuration")
def auth_config() -> AuthConfigResponse:
    settings = get_settings()
    return AuthConfigResponse(
        issuer=settings.identity_issuer,
        authorization_url=f"{settings.auth_gateway_url}/oauth2/authorize",
        token_url=f"{settings.auth_gateway_url}/oauth2/token",
        jwks_url=settings.identity_jwks_url,
        client_id=settings.auth_client_id,
        redirect_uri=settings.auth_redirect_uri,
        scope=settings.auth_scope,
        audience=settings.jwt_audience,
    )


@router.get("/me", summary="Validate the current G1 access token and return its claims")
def current_user(claims: dict[str, Any] = Depends(require_current_user)) -> dict[str, Any]:
    return {
        "subject": claims.get("sub"),
        "user_id": claims.get("uid"),
        "email": claims.get("email"),
        "roles": claims.get("roles", []),
        "establishments": claims.get("etablissements", []),
        "active_establishment": claims.get("etablissement_actif"),
    }
