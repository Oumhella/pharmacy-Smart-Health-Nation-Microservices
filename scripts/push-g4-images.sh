#!/usr/bin/env bash
# =============================================================================
# Build and push the 4 Group-4 BACKEND images to Docker Hub.
# docker-compose.central.yml pulls these; the 3 G4 frontends and the other groups
# build on the deploy host, so they are intentionally NOT pushed here.
#
#   DOCKERHUB_NAMESPACE=taha7486 IMAGE_TAG=latest ./scripts/push-g4-images.sh
#
# Reads DOCKERHUB_NAMESPACE and IMAGE_TAG from the environment or the root .env.
# Run `docker login` first (or it will prompt).
# =============================================================================
set -euo pipefail

cd "$(dirname "$0")/.."   # repository root

# Pick up DOCKERHUB_NAMESPACE / IMAGE_TAG from .env if not already in the environment.
if [ -f .env ]; then
  # shellcheck disable=SC1091
  set -a; . ./.env; set +a
fi

NS="${DOCKERHUB_NAMESPACE:-taha7486}"
TAG="${IMAGE_TAG:-latest}"

# service name -> build context (all have a Dockerfile at the context root).
# Images are published grouped as "<namespace>/g4-<service>".
services="ms-ai-grc ms-certification-dm-ia ms-macert-soc ms-mdp-clinique"

echo "Pushing G4 backend images to Docker Hub namespace '$NS', tag '$TAG'."
command -v docker >/dev/null 2>&1 || { echo "docker not found"; exit 1; }

# Make sure we are authenticated (no-op if already logged in).
docker login

for svc in $services; do
  img="$NS/g4-$svc:$TAG"
  echo "==> build $img  (context ./$svc)"
  docker build -t "$img" "./$svc"
  echo "==> push  $img"
  docker push "$img"
done

echo "Done. Pulled on the deploy host by docker-compose.central.yml."
