"""Read-only HTTP adapter for the public Pharmacy Sentinel API."""

from __future__ import annotations

import json
import logging
from http.client import HTTPException as HttpProtocolError
from typing import Any, Protocol

import httpx

from .config import Settings
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

logger = logging.getLogger(__name__)


class SentinelIntegrationError(RuntimeError):
    """Sentinel rejected or could not accept a private-pharmacy request."""


class SentinelUnavailable(RuntimeError):
    """Sentinel could not provide a valid response within the configured timeout."""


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


class PharmacySentinelClient:
    """Calls Sentinel's unauthenticated, read-only public endpoints."""

    def __init__(self, base_url: str, timeout_seconds: float = 3.0) -> None:
        self.base_url = base_url.rstrip("/")
        self.timeout_seconds = timeout_seconds

    def _get(self, path: str, params: dict[str, str] | None = None) -> list[dict[str, Any]]:
        url = f"{self.base_url}{path}"
        if params:
            url = f"{url}?{urlencode(params)}"
        request = Request(url, headers={"Accept": "application/json"})
        try:
            with urlopen(request, timeout=self.timeout_seconds) as response:
                payload = json.loads(response.read().decode("utf-8"))
        except (
            HTTPError,
            URLError,
            TimeoutError,
            OSError,
            HttpProtocolError,
            UnicodeDecodeError,
            json.JSONDecodeError,
        ) as exc:
            logger.warning("Pharmacy Sentinel request failed (%s)", type(exc).__name__)
            raise SentinelUnavailable("Pharmacy Sentinel is unavailable") from exc

        if not isinstance(payload, list) or any(not isinstance(row, dict) for row in payload):
            logger.warning("Pharmacy Sentinel returned an unexpected response for %s", path)
            raise SentinelUnavailable("Pharmacy Sentinel returned an invalid response")
        return payload

    def pharmacies(
        self,
        province_code: str | None = None,
        medication_id: str | None = None,
        on_duty: bool = False,
    ) -> list[dict[str, Any]]:
        # The current public Sentinel contract has no opening-hours or on-duty
        # fields. Avoid representing those unknown values as closed/open.
        if on_duty:
            return []

        params = {"province_code": province_code} if province_code else None
        offices = self._get("/api/v1/sentinel/public/pharmacies", params)
        normalized = [
            {
                "pharmacy_id": row.get("pharmacy_id"),
                "name": row.get("name"),
                "address": row.get("address"),
                "province_code": row.get("province_code"),
                "latitude": row.get("latitude"),
                "longitude": row.get("longitude"),
                "is_on_duty": None,
                "opening_hours": None,
                "is_available": None,
                "availability_last_updated_at": None,
            }
            for row in offices
        ]
        if not medication_id:
            return normalized

        provinces = {row["province_code"] for row in normalized if row.get("province_code")}
        availability: dict[str, dict[str, Any]] = {}
        if province_code:
            provinces = {province_code}
        for code in provinces:
            rows = self._get(
                "/api/v1/sentinel/public/availability",
                {"medication_id": medication_id, "province_code": code},
            )
            for row in rows:
                pharmacy_id = row.get("pharmacy_id")
                if pharmacy_id:
                    availability[str(pharmacy_id)] = row

        result: list[dict[str, Any]] = []
        for office in normalized:
            available = availability.get(str(office["pharmacy_id"]))
            if not available:
                continue
            office["is_available"] = True
            office["availability_last_updated_at"] = available.get("availability_last_updated_at")
            result.append(office)
        return result

    def medications(self, query: str) -> list[dict[str, Any]]:
        return self._get("/api/v1/sentinel/public/medications", {"query": query})

    def alerts(
        self, language: str | None = None, province_code: str | None = None
    ) -> list[dict[str, Any]]:
        # Sentinel's current public API does not expose a validated public-alert
        # endpoint. Keep the citizen endpoint empty until that contract exists.
        return []


class NullSentinelAdapter:
    """Explicitly disabled adapter for local/offline demos."""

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


class CombinedPharmacySentinelClient(PharmacySentinelClient):
    """Public read adapter plus the authenticated private-pharmacy request flow."""

    def __init__(self, settings: Settings) -> None:
        super().__init__(settings.pharmacy_sentinel_base_url or "", settings.pharmacy_sentinel_timeout_seconds)
        self._settings = settings

    def submit_pharmacy_integration_request(self, payload: dict[str, Any]) -> dict[str, Any]:
        base_url = (self._settings.pharmacy_sentinel_base_url or "").rstrip("/")
        token = self._settings.pharmacy_sentinel_api_token
        if not base_url or not token:
            raise SentinelIntegrationError("Sentinel integration URL or token is not configured")
        try:
            response = httpx.post(
                f"{base_url}{self._settings.pharmacy_sentinel_request_path}",
                json=payload,
                headers={"Accept": "application/json", "Content-Type": "application/json",
                         "Idempotency-Key": str(payload["externalRequestId"]), "Authorization": f"Bearer {token}"},
                timeout=self._settings.pharmacy_sentinel_timeout_seconds,
            )
        except httpx.HTTPError as exc:
            raise SentinelIntegrationError("Sentinel request failed") from exc
        if response.status_code != 202:
            raise SentinelIntegrationError(f"Sentinel returned HTTP {response.status_code}")
        try:
            data = response.json()
        except ValueError as exc:
            raise SentinelIntegrationError("Sentinel returned an invalid acceptance response") from exc
        request_id = data.get("requestId") if isinstance(data, dict) else None
        if not isinstance(data, dict) or data.get("status") != "PENDING_REVIEW":
            raise SentinelIntegrationError("Sentinel returned an invalid acceptance response")
        if not isinstance(request_id, str) or not request_id.strip():
            raise SentinelIntegrationError("Sentinel returned an invalid acceptance response")
        return {"accepted": True, "status": "PENDING_SENTINEL_REVIEW", "sentinelRequestId": request_id}