#!/usr/bin/env sh
set -eu

IMAGE="${1:-pip/studio-feedparser-worker:1.0.1}"
TRIVY_IMAGE="${TRIVY_IMAGE:-aquasec/trivy:0.72.0}"

if command -v trivy >/dev/null 2>&1; then
  exec trivy image \
    --scanners vuln \
    --exit-code 1 \
    --severity HIGH,CRITICAL \
    "$IMAGE"
fi

if command -v docker >/dev/null 2>&1; then
  CACHE_DIR="${TRIVY_CACHE_DIR:-${TMPDIR:-/tmp}/pip-studio-trivy-cache}"
  mkdir -p "$CACHE_DIR"
  exec docker run --rm \
    -v /var/run/docker.sock:/var/run/docker.sock \
    -v "$CACHE_DIR:/root/.cache/trivy" \
    "$TRIVY_IMAGE" image \
    --scanners vuln \
    --exit-code 1 \
    --severity HIGH,CRITICAL \
    "$IMAGE"
fi

echo "Trivy or Docker is required to scan the Worker image." >&2
exit 127
