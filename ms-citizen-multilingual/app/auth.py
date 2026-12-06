from typing import Any

import jwt
from fastapi import Depends, HTTPException, status
from fastapi.security import OAuth2AuthorizationCodeBearer

from .config import get_settings

settings = get_settings()

oauth2_scheme = OAuth2AuthorizationCodeBearer(
    authorizationUrl=f"{settings.auth_gateway_url}/oauth2/authorize",
    tokenUrl=f"{settings.auth_gateway_url}/oauth2/token",
    scopes={"openid": "OpenID Connect citizen session"},
    auto_error=False,
)


def _roles(claims: dict[str, Any]) -> list[str]:
    value = claims.get("roles", [])
    if isinstance(value, str):
        return [value]
    return [str(role) for role in value] if isinstance(value, list) else []


def decode_access_token(token: str) -> dict[str, Any]:
    """Validate a G1 access token using the identity service JWKS endpoint."""
    try:
        jwks_client = jwt.PyJWKClient(settings.identity_jwks_url)
        signing_key = jwks_client.get_signing_key_from_jwt(token)
        claims = jwt.decode(
            token,
            signing_key.key,
            algorithms=["RS256"],
            audience=settings.jwt_audience,
            issuer=settings.identity_issuer,
        )
    except (jwt.PyJWTError, OSError, ValueError) as exc:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or expired access token",
            headers={"WWW-Authenticate": "Bearer"},
        ) from exc

    claims["roles"] = _roles(claims)
    return claims


def require_current_user(token: str | None = Depends(oauth2_scheme)) -> dict[str, Any]:
    if not token:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Authentication required",
            headers={"WWW-Authenticate": "Bearer"},
        )
    return decode_access_token(token)
