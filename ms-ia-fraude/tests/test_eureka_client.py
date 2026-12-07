import asyncio
import json

import httpx
import pytest
from fastapi.testclient import TestClient

import eureka_client
from eureka_client import EurekaClient
from main import app


APP_PATH = "/eureka/apps/MS-IA-FRAUDE"
INSTANCE_PATH = f"{APP_PATH}/ms-ia-fraude:10.0.0.12:8003"


@pytest.fixture(autouse=True)
def configurer_eureka(monkeypatch):
    monkeypatch.setenv("EUREKA_URL", "http://service-registry:8761/eureka/")
    monkeypatch.setenv("EUREKA_INSTANCE_HOSTNAME", "ms-ia-fraude")
    monkeypatch.setenv("EUREKA_INSTANCE_IP_ADDRESS", "10.0.0.12")
    for name in ("EUREKA_ENABLED", "EUREKA_APP_NAME", "EUREKA_VIP_ADDRESS", "SERVICE_PORT"):
        monkeypatch.delenv(name, raising=False)


def test_inscription_initiale():
    def repondre(request):
        assert (request.method, request.url.path) == ("POST", APP_PATH)
        assert request.headers["Content-Type"] == "application/json"
        assert json.loads(request.content) == {
            "instance": {
                "instanceId": "ms-ia-fraude:10.0.0.12:8003",
                "hostName": "ms-ia-fraude",
                "app": "MS-IA-FRAUDE",
                "ipAddr": "10.0.0.12",
                "vipAddress": "ms-ia-fraude",
                "secureVipAddress": "ms-ia-fraude",
                "status": "UP",
                "port": {"$": 8003, "@enabled": "true"},
                "securePort": {"$": 443, "@enabled": "false"},
                "healthCheckUrl": "http://10.0.0.12:8003/health",
                "statusPageUrl": "http://10.0.0.12:8003/docs",
                "homePageUrl": "http://10.0.0.12:8003/",
                "dataCenterInfo": {
                    "@class": "com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo",
                    "name": "MyOwn",
                },
                "leaseInfo": {"renewalIntervalInSecs": 30, "durationInSecs": 90},
                "metadata": {"framework": "fastapi"},
            }
        }
        requetes.append(request)
        return httpx.Response(204)

    async def executer():
        async with httpx.AsyncClient(transport=httpx.MockTransport(repondre)) as client:
            await EurekaClient(client).register()

    requetes = []
    asyncio.run(executer())
    assert len(requetes) == 1


@pytest.mark.parametrize(
    ("statut", "requetes_attendues"),
    [
        (200, [("PUT", INSTANCE_PATH)]),
        (404, [("PUT", INSTANCE_PATH), ("POST", APP_PATH)]),
    ],
    ids=["renouvellement", "reinscription"],
)
def test_heartbeat(statut, requetes_attendues):
    requetes = []

    def repondre(request):
        requetes.append((request.method, request.url.path))
        return httpx.Response(statut if request.method == "PUT" else 204)

    async def executer():
        async with httpx.AsyncClient(transport=httpx.MockTransport(repondre)) as client:
            await EurekaClient(client).heartbeat()

    asyncio.run(executer())
    assert requetes == requetes_attendues


def test_cycle_de_vie_fastapi(monkeypatch):
    requetes = []

    def repondre(request):
        requetes.append((request.method, request.url.path))
        return httpx.Response(204 if request.method == "POST" else 200)

    client_eureka = httpx.AsyncClient(transport=httpx.MockTransport(repondre))
    monkeypatch.setattr(eureka_client.httpx, "AsyncClient", lambda **kwargs: client_eureka)
    monkeypatch.setenv("EUREKA_ENABLED", "true")

    with TestClient(app) as client:
        assert requetes == [("POST", APP_PATH)]
        response = client.get("/health")
        assert response.status_code == 200
        assert response.json() == {"status": "UP"}

    assert requetes == [("POST", APP_PATH), ("DELETE", INSTANCE_PATH)]
    assert client_eureka.is_closed


def test_eureka_desactive_par_defaut_sous_pytest(monkeypatch):
    def client_inattendu(**kwargs):
        pytest.fail("Eureka doit être désactivé par défaut sous pytest.")

    monkeypatch.setattr(eureka_client.httpx, "AsyncClient", client_inattendu)
    with TestClient(app) as client:
        assert client.get("/health").status_code == 200


def test_eureka_indisponible_puis_retabli(monkeypatch):
    requetes = []

    async def executer():
        reinscrit = asyncio.Event()

        def repondre(request):
            requetes.append(request.method)
            if len(requetes) == 1 or request.method == "DELETE":
                raise httpx.ConnectError("Eureka indisponible", request=request)
            if len(requetes) == 2:
                raise httpx.ReadTimeout("Eureka indisponible", request=request)
            if len(requetes) == 3:
                return httpx.Response(404)
            if request.method == "POST":
                reinscrit.set()
                return httpx.Response(204)
            return httpx.Response(200)

        async with httpx.AsyncClient(transport=httpx.MockTransport(repondre)) as client:
            eureka = EurekaClient(client)
            monkeypatch.setattr(eureka_client, "HEARTBEAT_INTERVAL", 0)
            async with eureka.lifespan():
                await asyncio.wait_for(reinscrit.wait(), timeout=1)

    asyncio.run(executer())
    assert requetes[:4] == ["POST", "PUT", "PUT", "POST"]
    assert requetes[-1] == "DELETE"
