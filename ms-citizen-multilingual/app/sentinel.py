"""Server-to-server adapter for the Pharmacy Sentinel service.

The Citizen Layer never reads Sentinel's database. Public portal requests are
validated and stored locally, then this adapter forwards the reviewed contract
to Sentinel over HTTP. The base URL and bearer token are server-side
configuration only; nothing is ever called directly from the browser.
"""

from typing import Any, Protocol

import httpx

from .config import Settings


class SentinelIntegrationError(RuntimeError):
    pass


class SentinelAdapter(Protocol):
    def pharmacies(
        self,
        province_code: str | None = None,
        medication_id: str | None = None,
        on_duty: bool = False,
    ) -> list[dict[str, Any]]: ...

    def medications(self, query: str) -> list[dict[str, Any]]: ...

    def alerts(
        self, language: str | None = None, province_code: str | None = None
    ) -> list[dict[str, Any]]: ...

    def submit_pharmacy_integration_request(self, payload: dict[str, Any]) -> dict[str, Any] | None: ...


class NullSentinelAdapter:
    """No Sentinel contract yet: every lookup returns nothing."""

    def pharmacies(
        self,
        province_code: str | None = None,
        medication_id: str | None = None,
        on_duty: bool = False,
    ) -> list[dict[str, Any]]:
        return []

    def medications(self, query: str) -> list[dict[str, Any]]:
        return []

    def alerts(
        self, language: str | None = None, province_code: str | None = None
    ) -> list[dict[str, Any]]:
        return []

    def submit_pharmacy_integration_request(self, payload: dict[str, Any]) -> dict[str, Any] | None:
        del payload
        return None


class HttpSentinelAdapter(NullSentinelAdapter):
    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    def submit_pharmacy_integration_request(self, payload: dict[str, Any]) -> dict[str, Any]:
        base_url = (self._settings.pharmacy_sentinel_base_url or "").rstrip("/")
        if not base_url or not self._settings.pharmacy_sentinel_api_token:
            raise SentinelIntegrationError("Sentinel integration URL or token is not configured")
        url = f"{base_url}{self._settings.pharmacy_sentinel_request_path}"
        headers = {
            "Accept": "application/json",
            "Content-Type": "application/json",
            "Idempotency-Key": str(payload["externalRequestId"]),
            "Authorization": f"Bearer {self._settings.pharmacy_sentinel_api_token}",
        }
        try:
            response = httpx.post(
                url,
                json=payload,
                headers=headers,
                timeout=self._settings.pharmacy_sentinel_timeout_seconds,
            )
        except httpx.HTTPError as exc:
            raise SentinelIntegrationError("Sentinel request failed") from exc
        if response.status_code != 202:
            raise SentinelIntegrationError(f"Sentinel returned HTTP {response.status_code}")
        try:
            data = response.json()
        except ValueError:
            raise SentinelIntegrationError("Sentinel returned an invalid acceptance response")
        if not isinstance(data, dict):
            raise SentinelIntegrationError("Sentinel returned an invalid acceptance response")
        request_id = data.get("requestId")
        if data.get("status") != "PENDING_REVIEW" or not isinstance(request_id, str) or not request_id.strip():
            raise SentinelIntegrationError("Sentinel returned an invalid acceptance response")
        return {
            "accepted": True,
            "status": "PENDING_SENTINEL_REVIEW",
            "sentinelRequestId": request_id,
        }
