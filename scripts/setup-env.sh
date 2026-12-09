#!/usr/bin/env bash
# Fills the .env files of service-registry, ms-identite-ins and api-gateway, and creates the JWT
# signing keystore of ms-identite-ins. School-project setup:
#   - the OTHER GROUPS' machine clients all get the same shared secret (SHARED_CLIENT_SECRET below,
#     also in SHARED-TEST-CREDENTIALS.md), so every group can test without waiting for a secret;
#   - the platform's own secrets (back-office client, keystore, database, Redis, super admin) are
#     random, generated on this machine, and stay in the .env files only.
#
# Usage (from the repository root, on each control-plane LXC):
#   scripts/setup-env.sh [--registry-ip IP] [--gateway-ip IP] [--identity-ip IP]
# The templates already hold the shared deployment plan's addresses (registry 172.16.1.241, gateway
# 172.16.1.242, identity 172.16.1.243, group LXCs 172.16.1.221-.225): no option is needed. Use one only
# if that control-plane address changes; it replaces the plan's address in the .env files created.
#
# Safe to run again: a .env that already exists is kept (IPs are only applied when it is created),
# and a secret that already has a value is never changed (MySQL only reads its passwords when its
# volume is first created). Only the shared client secret is always (re)written.
set -euo pipefail

SHARED_CLIENT_SECRET="c5ec1788456952235dd4beb39a5d56e60508452f00300ef60fabdb31bf29f7c1"

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
REGISTRY_IP="" GATEWAY_IP="" IDENTITY_IP=""
while [ $# -gt 0 ]; do
  case "$1" in
    --registry-ip) REGISTRY_IP="$2"; shift 2 ;;
    --gateway-ip)  GATEWAY_IP="$2"; shift 2 ;;
    --identity-ip) IDENTITY_IP="$2"; shift 2 ;;
    -h|--help)     sed -n '2,19p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1 (see --help)" >&2; exit 1 ;;
  esac
done

command -v openssl >/dev/null || { echo "openssl is required" >&2; exit 1; }
random() { openssl rand -hex 32; }

current() { grep -E "^$2=" "$1" | tail -1 | cut -d= -f2- || true; }

set_var() {  # file key value: replace the line (value taken literally), or append it
  if grep -qE "^$2=" "$1"; then
    KEY="$2" VALUE="$3" awk 'index($0, ENVIRON["KEY"] "=") == 1 { print ENVIRON["KEY"] "=" ENVIRON["VALUE"]; next } { print }' \
      "$1" > "$1.tmp" && cat "$1.tmp" > "$1" && rm -f "$1.tmp"
  else
    printf '%s=%s\n' "$2" "$3" >> "$1"
  fi
}

private_secret() {  # file key: generate only if empty or still a CHANGE-ME placeholder
  local value; value="$(current "$1" "$2")"
  if [ -z "$value" ] || [[ "$value" == CHANGE-ME* ]]; then
    set_var "$1" "$2" "$(random)"
    echo "  $2: generated"
  else
    echo "  $2: kept"
  fi
}

# Creates <service>/.env from .env.example (with the IPs replaced) if it does not exist yet.
create_env() {
  local dir="$ROOT/$1"
  if [ -f "$dir/.env" ]; then
    echo "  $1/.env exists: kept (IPs not changed)"
    return
  fi
  cp "$dir/.env.example" "$dir/.env"
  chmod 600 "$dir/.env"
  [ -n "$REGISTRY_IP" ] && sed -i "s/172\.16\.1\.241\b/$REGISTRY_IP/g" "$dir/.env"
  [ -n "$GATEWAY_IP" ]  && sed -i "s/172\.16\.1\.242\b/$GATEWAY_IP/g" "$dir/.env"
  [ -n "$IDENTITY_IP" ] && sed -i "s/172\.16\.1\.243\b/$IDENTITY_IP/g" "$dir/.env"
  if [ -n "$GATEWAY_IP" ] && [ "${GATEWAY_IP%.*}" != "172.16.1" ] && [ "$1" = "api-gateway" ]; then
    # browsers of the gateway's /24 network may get X-Forwarded-* (keeps the login on the gateway)
    local prefix; prefix="$(printf '%s' "${GATEWAY_IP%.*}" | sed 's/\./\\./g')"
    set_var "$dir/.env" GATEWAY_TRUSTED_PROXIES "'${prefix}\.\d{1,3}|127\.0\.0\.1|0:0:0:0:0:0:0:1'"
  fi
  echo "  $1/.env created from .env.example"
}

echo "== .env files"
for service in service-registry ms-identite-ins api-gateway; do create_env "$service"; done

ID_ENV="$ROOT/ms-identite-ins/.env"
GW_ENV="$ROOT/api-gateway/.env"

echo "== ms-identite-ins: production profile, clients created at startup"
set_var "$ID_ENV" SPRING_PROFILES_ACTIVE ""
set_var "$ID_ENV" SEED_CLIENTS true

echo "== ms-identite-ins: platform secrets (random, kept in .env only)"
for key in JWT_KEYSTORE_PASSWORD DB_PASSWORD MYSQL_ROOT_PASSWORD DEV_CLIENT_SECRET DEV_BACKOFFICE_CLIENT_SECRET SUPER_ADMIN_PASSWORD; do
  private_secret "$ID_ENV" "$key"
done

echo "== ms-identite-ins: other groups' machine clients (shared secret)"
for prefix in ENTREPOT DPI_INGEST MDP_CLINIQUE MACERT_SOC CERTIFICATION_DM_IA \
              IDENTITE_INS IA_FRAUDE CITIZEN_MULTILINGUAL PHARMACY_SENTINEL_SERVICE HEALTH_DATA_EXCHANGE; do
  set_var "$ID_ENV" "${prefix}_CLIENT_SECRET" "$SHARED_CLIENT_SECRET"
done
echo "  10 clients set"

echo "== api-gateway: Redis password"
private_secret "$GW_ENV" REDIS_PASSWORD

echo "== ms-identite-ins: JWT signing keystore"
KEYSTORE="$ROOT/ms-identite-ins/secrets/identity-signing.p12"
if [ -f "$KEYSTORE" ]; then
  echo "  secrets/identity-signing.p12 exists: kept (changing it logs everyone out)"
else
  mkdir -p "$(dirname "$KEYSTORE")"
  STOREPASS="$(current "$ID_ENV" JWT_KEYSTORE_PASSWORD)"
  ALIAS="$(current "$ID_ENV" JWT_KEY_ALIAS)"; ALIAS="${ALIAS:-identity-signing}"
  KS_DIR="$(dirname "$KEYSTORE")"
  if command -v docker >/dev/null; then
    docker run --rm -u "$(id -u):$(id -g)" -v "$KS_DIR:/out" eclipse-temurin:21-jre-alpine \
      keytool -genkeypair -alias "$ALIAS" -keyalg RSA -keysize 3072 -storetype PKCS12 \
              -keystore /out/identity-signing.p12 -dname "CN=ms-identite-ins" -validity 825 \
              -storepass "$STOREPASS" -keypass "$STOREPASS" >/dev/null
  else
    keytool -genkeypair -alias "$ALIAS" -keyalg RSA -keysize 3072 -storetype PKCS12 \
            -keystore "$KEYSTORE" -dname "CN=ms-identite-ins" -validity 825 \
            -storepass "$STOREPASS" -keypass "$STOREPASS" >/dev/null
  fi
  chmod 644 "$KEYSTORE"   # readable by the non-root user of the container
  echo "  secrets/identity-signing.p12 created (alias $ALIAS)"
fi

echo
echo "Done. Next:"
echo "  - check the IPs, CORS_ALLOWED_ORIGINS and the *_REDIRECT_URIS in the three .env files (see ENV-GUIDE.md);"
echo "  - SMTP: set SMTP_* in ms-identite-ins/.env, or OTP_LOG_CODES=true for the demo;"
echo "  - super admin login: $(current "$ID_ENV" SUPER_ADMIN_EMAIL) / password = SUPER_ADMIN_PASSWORD in ms-identite-ins/.env;"
echo "  - other groups: send them SHARED-TEST-CREDENTIALS.md (the shared client secret is in it)."
echo "Never share DEV_BACKOFFICE_CLIENT_SECRET: it can create, change and deactivate every account."
