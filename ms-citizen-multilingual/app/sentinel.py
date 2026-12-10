"""Adapters for the Pharmacy Sentinel service.

The Citizen Layer never reads Sentinel's database. Public pharmacy and
medication reads use Sentinel's unauthenticated public API; pharmacy
integration requests are validated and stored locally, then relayed
server-to-server from the reviewed contract. The browser calls neither.
"""

from __future__ import annotations

import json
import logging
from typing import Any, Protocol
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

import httpx

from .config import Settings

logger = logging.getLogger(__name__)


class SentinelUnavailable(RuntimeError):
    """Sentinel could not provide a valid response within the configured timeout."""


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
        except (HTTPError, URLError, TimeoutError, OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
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


class HttpSentinelAdapter(NullSentinelAdapter):
    """Reads Sentinel's public API and relays integration requests to it."""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings
        self._public = PharmacySentinelClient(
            settings.pharmacy_sentinel_base_url or "",
            timeout_seconds=settings.pharmacy_sentinel_timeout_seconds,
        )

    def pharmacies(
        self,
        province_code: str | None = None,
        medication_id: str | None = None,
        on_duty: bool = False,
    ) -> list[dict[str, Any]]:
        return self._public.pharmacies(province_code, medication_id, on_duty)

    def medications(self, query: str) -> list[dict[str, Any]]:
        return self._public.medications(query)

    def alerts(
        self, language: str | None = None, province_code: str | None = None
    ) -> list[dict[str, Any]]:
        return self._public.alerts(language, province_code)

    def submit_pharmacy_integration_request(self, payload: dict[str, Any]) -> dict[str, Any]:
        base_url = (self._settings.pharmacy_sentinel_base_url or "").rstrip("/")
        url = f"{base_url}{self._settings.pharmacy_sentinel_request_path}"
        headers = {
            "Accept": "application/json",
            "Content-Type": "application/json",
            "Idempotency-Key": str(payload["externalRequestId"]),
        }
        if self._settings.pharmacy_sentinel_api_token:
            headers["Authorization"] = f"Bearer {self._settings.pharmacy_sentinel_api_token}"
        try:
            response = httpx.post(
                url,
                json=payload,
                headers=headers,
                timeout=self._settings.pharmacy_sentinel_timeout_seconds,
            )
        except httpx.HTTPError as exc:
            raise SentinelIntegrationError("Sentinel request failed") from exc
        if response.status_code not in (200, 201, 202, 409):
            raise SentinelIntegrationError(f"Sentinel returned HTTP {response.status_code}")
        try:
            data = response.json()
        except ValueError:
            data = {}
        return {
            "accepted": response.status_code in (200, 201, 202, 409),
            "status": data.get("status", "PENDING_SENTINEL_REVIEW"),
            "sentinelRequestId": data.get("requestId") or data.get("sentinelRequestId"),
        }
