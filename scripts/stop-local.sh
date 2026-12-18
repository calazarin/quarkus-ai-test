#!/usr/bin/env bash
# Stop the whole system started by scripts/start-local.sh (compose `full` profile).
#
# Usage: scripts/stop-local.sh [--purge]
#   (no flag)  stop and remove the containers and network; keep the data volumes
#              (MongoDB, RabbitMQ, Elasticsearch, Grafana, ...), so the next start picks it up
#   --purge    also delete the data volumes. Everything stored locally is lost.
#
# Exit codes: 0 stopped; 1 compose failed or an unknown argument was given.
set -euo pipefail
cd "$(dirname "$0")/.."

case "${1:-}" in
  "")
    docker compose -f infra/docker-compose.yml --profile full down
    echo "System stopped; data volumes kept."
    ;;
  --purge)
    docker compose -f infra/docker-compose.yml --profile full down --volumes
    echo "System stopped; data volumes deleted."
    ;;
  *)
    echo "Unknown argument: $1 (use --purge or nothing)" >&2
    exit 1
    ;;
esac
