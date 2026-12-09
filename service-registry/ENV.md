# service-registry: environment variables

Every variable of `service-registry/.env`, with its allowed values. Shared rules (secrets, formats, start order, values that must match other services): [../ENV-GUIDE.md](../ENV-GUIDE.md).

The registry has no secret. Every variable is optional: without a `.env`, the registry starts as a standalone node.

## In `.env.example`

| Variable | Status | Allowed values | Default | Example | Guidelines |
|---|---|---|---|---|---|
| `EUREKA_INSTANCE_HOSTNAME` | **Check** | IP or DNS name of this host, reachable by the other hosts | `localhost` | `172.16.1.241` | Put the host's (LXC container's) LAN IP. It is shown on the dashboard and builds the default peer URL. Not a Docker IP (`172.x`). |
| `EUREKA_PEER_URLS` | Optional | Comma-separated list of `http://<host>:8761/eureka/` | this node: `http://<EUREKA_INSTANCE_HOSTNAME>:8761/eureka/` | `http://172.16.1.241:8761/eureka/` | Leave it commented out for a single registry (our case). For two registries, list both and also set the two "Advanced" variables `EUREKA_REGISTER_WITH_EUREKA` and `EUREKA_FETCH_REGISTRY` to `true`. Keep the final `/eureka/`. |
| `EUREKA_SELF_PRESERVATION` | Optional | `true`, `false` | `true` | `true` | Keep `true` on a server: a short network blip then does not empty the registry. `false` only in local development, to see stopped services disappear faster. |
| `EUREKA_DASHBOARD_ENABLED` | Optional | `true`, `false` | `true` | `true` | The dashboard (`http://<host>:8761/`) has no login. Keep `true` while port 8761 is reachable only from the internal network; otherwise set `false`. |
| `JAVA_OPTS` | Optional | JVM options | `-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError` | same | The heap takes 75 % of the container's memory limit; on OutOfMemoryError the JVM stops and Docker restarts it. If the LXC has no memory limit, use a fixed heap such as `-Xmx256m -XX:+ExitOnOutOfMemoryError`. The registry needs about 256 MB. |
| `IMAGE_TAG` | Optional | Any Docker tag: letters, digits, `.`, `_`, `-` | `latest` | `2026-12-07` or `ba05882` | Tag of the image built by `docker compose up --build`. A date or commit lets you go back to an older image. |

## Advanced (not in `.env.example`)

Leave these out of `.env` unless you have the reason given.

| Variable | Allowed values | Default | When to set it |
|---|---|---|---|
| `SERVER_PORT` | port | `8761` | **Do not set**: `docker-compose.yml` publishes 8761, and every service's `EUREKA_URL` uses it. |
| `EUREKA_INSTANCE_PREFER_IP_ADDRESS` | `true`, `false` | `false` | `true` if `EUREKA_INSTANCE_HOSTNAME` is a name that other hosts cannot resolve. With an IP in `EUREKA_INSTANCE_HOSTNAME` it changes nothing. |
| `EUREKA_REGISTER_WITH_EUREKA` | `true`, `false` | `false` | `true` only with two or more registries in `EUREKA_PEER_URLS`. |
| `EUREKA_FETCH_REGISTRY` | `true`, `false` | `false` | Same as above. |
| `EUREKA_RENEWAL_PERCENT_THRESHOLD` | decimal between `0` and `1` | `0.85` | Self-preservation starts when fewer than this share of heartbeats arrive. Leave it. |
| `EUREKA_EVICTION_INTERVAL_MS` | milliseconds | `60000` | How often dead instances are removed. Lower it (e.g. `10000`) to forget a crashed service faster. |
| `EUREKA_RESPONSE_CACHE_UPDATE_INTERVAL_MS` | milliseconds | `30000` | How long the registry keeps answering with a cached list. Lowering it (e.g. `5000`) shortens the window of 503 errors after a service restarts (finding F3). |

## Common mistakes

- **`EUREKA_INSTANCE_HOSTNAME=localhost` on a server.** Other hosts then get `localhost` as the peer address. Put the LAN IP.
- **Port 8761 open to the Internet.** Anyone can read the platform's internal addresses. Keep it on the LAN only, or set `EUREKA_DASHBOARD_ENABLED=false`.
- **Starting the registry last.** The other services retry, but start it first to avoid noise in their logs.

## Check after start

- `docker logs service-registry` ends with `Started ServiceRegistryApplication`.
- `http://<host>:8761/` shows the dashboard. After the other services start, it lists `MS-IDENTITE-INS` and `API-GATEWAY` with their hosts' IPs, not `172.x` addresses.
