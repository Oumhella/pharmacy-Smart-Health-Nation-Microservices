#!/usr/bin/env bash
# Runs one control-plane service of deploy-compose.control.yml with its own .env.
#
# Usage (from anywhere in the repository, on the service's LXC):
#   scripts/control-plane.sh registry|gateway|identity|kafka [compose command...]
# Without a command: up -d --build. Examples:
#   scripts/control-plane.sh identity                 # start (build the image first)
#   scripts/control-plane.sh identity logs -f         # follow the logs
#   scripts/control-plane.sh gateway ps               # status
#   scripts/control-plane.sh kafka down               # stop (volumes are kept)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PROFILE="${1:-}"
case "$PROFILE" in
  registry) ENV_FILE="$ROOT/service-registry/.env" ;;
  gateway)  ENV_FILE="$ROOT/api-gateway/.env" ;;
  identity) ENV_FILE="$ROOT/ms-identite-ins/.env" ;;
  kafka)    ENV_FILE="" ;;
  *) echo "Usage: $0 registry|gateway|identity|kafka [compose command...]" >&2; exit 1 ;;
esac
shift
[ $# -gt 0 ] || set -- up -d --build

ARGS=(-f "$ROOT/deploy-compose.control.yml" --profile "$PROFILE")
if [ -n "$ENV_FILE" ]; then
  [ -f "$ENV_FILE" ] || { echo "$ENV_FILE is missing: run scripts/setup-env.sh first." >&2; exit 1; }
  ARGS=(--env-file "$ENV_FILE" "${ARGS[@]}")
fi
if [ "$PROFILE" = identity ] && [ ! -f "$ROOT/ms-identite-ins/secrets/identity-signing.p12" ]; then
  echo "ms-identite-ins/secrets/identity-signing.p12 is missing: run scripts/setup-env.sh first." >&2; exit 1
fi

exec docker compose "${ARGS[@]}" "$@"
