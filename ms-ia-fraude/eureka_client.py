"""Inscription de l'API FastAPI auprès du registre Eureka."""

import asyncio
import logging
import os
import socket
from contextlib import asynccontextmanager, suppress

import httpx


logger = logging.getLogger(__name__)
HEARTBEAT_INTERVAL = 30
LEASE_DURATION = 90


class EurekaClient:
    def __init__(self, client: httpx.AsyncClient):
        self.client = client
        registry_url = os.getenv("EUREKA_URL", "http://localhost:8761/eureka").rstrip("/")
        app_name = os.getenv("EUREKA_APP_NAME", "MS-IA-FRAUDE").upper()
        vip_address = os.getenv("EUREKA_VIP_ADDRESS", "ms-ia-fraude")
        local_hostname = socket.gethostname()
        hostname = os.getenv("EUREKA_INSTANCE_HOSTNAME") or local_hostname
        ip_address = os.getenv("EUREKA_INSTANCE_IP_ADDRESS")
        if not ip_address:
            try:
                ip_address = socket.gethostbyname(local_hostname)
            except OSError:
                ip_address = "127.0.0.1"
        port = int(os.getenv("SERVICE_PORT", "8003"))
        instance_id = f"{vip_address}:{ip_address}:{port}"
        url_host = f"[{ip_address}]" if ":" in ip_address else ip_address
        home_url = f"http://{url_host}:{port}/"

        self.app_url = f"{registry_url}/apps/{app_name}"
        self.instance_url = f"{self.app_url}/{instance_id}"
        self.payload = {
            "instance": {
                "instanceId": instance_id,
                "hostName": hostname,
                "app": app_name,
                "ipAddr": ip_address,
                "vipAddress": vip_address,
                "secureVipAddress": vip_address,
                "status": "UP",
                "port": {"$": port, "@enabled": "true"},
                "securePort": {"$": 443, "@enabled": "false"},
                "healthCheckUrl": f"{home_url}health",
                "statusPageUrl": f"{home_url}docs",
                "homePageUrl": home_url,
                "dataCenterInfo": {
                    "@class": "com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo",
                    "name": "MyOwn",
                },
                "leaseInfo": {
                    "renewalIntervalInSecs": HEARTBEAT_INTERVAL,
                    "durationInSecs": LEASE_DURATION,
                },
                "metadata": {"framework": "fastapi"},
            }
        }

    async def _request(
        self, method: str, url: str, expected: tuple[int, ...], **kwargs
    ) -> int | None:
        try:
            response = await self.client.request(method, url, **kwargs)
        except (httpx.RequestError, httpx.InvalidURL) as error:
            logger.warning("Requête Eureka %s indisponible (%s).", method, type(error).__name__)
            return None
        if response.status_code not in expected:
            logger.warning("Requête Eureka %s refusée (HTTP %s).", method, response.status_code)
        return response.status_code

    async def register(self) -> None:
        await self._request("POST", self.app_url, (204, 200), json=self.payload)

    async def heartbeat(self) -> None:
        status = await self._request("PUT", self.instance_url, (200, 404))
        if status == 404:
            await self.register()

    async def _heartbeat_loop(self) -> None:
        while True:
            await asyncio.sleep(HEARTBEAT_INTERVAL)
            await self.heartbeat()

    async def deregister(self) -> None:
        await self._request("DELETE", self.instance_url, (200, 404))

    @asynccontextmanager
    async def lifespan(self):
        await self.register()
        heartbeat_task = asyncio.create_task(self._heartbeat_loop())
        try:
            yield
        finally:
            heartbeat_task.cancel()
            with suppress(asyncio.CancelledError):
                await heartbeat_task
            await self.deregister()


@asynccontextmanager
async def eureka_lifespan():
    default_enabled = "false" if "PYTEST_CURRENT_TEST" in os.environ else "true"
    if os.getenv("EUREKA_ENABLED", default_enabled).strip().lower() != "true":
        yield
        return

    async with httpx.AsyncClient(timeout=2.0) as client:
        async with EurekaClient(client).lifespan():
            yield
