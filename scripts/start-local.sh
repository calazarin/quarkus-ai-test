#!/usr/bin/env bash
# Start the whole system (compose `full` profile), wait until it is healthy, and print
# the local URLs for the front end, Grafana, Kibana and MongoDB.
#
# Usage: scripts/start-local.sh [--build]
#   --build                 rebuild the three Quarkus images and the front end image first
#                           (slow: runs the Gradle tests too)
#   START_TIMEOUT_SECONDS   how long all containers may take to become healthy (default 600)
#
# Ports, the image tag and the Grafana password come from the environment, else infra/.env
# (copy infra/.env.example), else the compose defaults.
#
# Exit codes: 0 the stack is healthy; 1 a build, start or health check failed.
set -euo pipefail
cd "$(dirname "$0")/.."

compose=(docker compose -f infra/docker-compose.yml --profile full)

# Read KEY from the environment, else infra/.env, else the default.
setting() {
  local key=$1 default=$2 value=""
  if [ -n "${!key:-}" ]; then
    value=${!key}
  elif [ -f infra/.env ]; then
    value=$(sed -n "s/^${key}=//p" infra/.env | tail -n 1)
  fi
  echo "${value:-$default}"
}

tag=$(setting APP_IMAGE_TAG 0.1.0-SNAPSHOT)

if [ "${1:-}" = "--build" ]; then
  # Build and configuration caches can restore outputs without creating the images, so turn them off.
  ./gradlew build --no-build-cache --no-configuration-cache -Dquarkus.container-image.build=true -Dquarkus.container-image.tag="$tag"
  docker build -t "message-delivery/frontend:$tag" frontend
fi

# Compose would try to pull a missing local image from a registry and fail with a misleading
# "pull access denied", so check for the app images first.
missing=""
for name in bff message-processor subscriber-service frontend; do
  if ! docker image inspect "message-delivery/$name:$tag" >/dev/null 2>&1; then
    missing+=" message-delivery/$name:$tag"
  fi
done
if [ -n "$missing" ]; then
  echo "Missing local image(s):$missing. Run scripts/start-local.sh --build." >&2
  exit 1
fi

"${compose[@]}" up -d

# `up --wait` fails on the one-shot kibana-init (it exits 0 by design), so poll instead.
deadline=$(( $(date +%s) + ${START_TIMEOUT_SECONDS:-600} ))
while :; do
  pending=0
  failed=""
  while IFS='|' read -r service state health code; do
    if [ "$state" = running ] && [ "$health" != starting ] && [ "$health" != unhealthy ]; then
      continue  # running, and healthy or without a health check
    fi
    if [ "$state" = exited ] && [ "$code" = 0 ]; then
      continue  # one-shot job that finished
    fi
    if [ "$health" = unhealthy ] || [ "$state" = exited ]; then
      failed+=" $service"
    else
      pending=1
    fi
  done < <("${compose[@]}" ps -a --format '{{.Service}}|{{.State}}|{{.Health}}|{{.ExitCode}}')

  if [ -n "$failed" ]; then
    echo "Not healthy:$failed (see: ${compose[*]} logs <service>)" >&2
    exit 1
  fi
  if [ "$pending" = 0 ]; then
    break
  fi
  if [ "$(date +%s)" -ge "$deadline" ]; then
    echo "Timed out waiting for the stack to become healthy" >&2
    exit 1
  fi
  sleep 3
done

echo
echo "System is up. Use these URLs:"
printf '  %-11s %s\n' "Front end" "http://localhost:$(setting FRONTEND_PORT 3000)"
printf '  %-11s %s\n' "Grafana" "http://localhost:$(setting GRAFANA_PORT 3001)  (user admin, password $(setting GRAFANA_ADMIN_PASSWORD admin))"
printf '  %-11s %s\n' "Kibana" "http://localhost:$(setting KIBANA_PORT 5601)"
printf '  %-11s %s\n' "MongoDB" "mongodb://localhost:$(setting MONGODB_PORT 27017)  (no login)"
printf '  %-11s %s\n' "RabbitMQ" "http://localhost:$(setting RABBITMQ_UI_PORT 15672)  (user $(setting RABBITMQ_USERNAME message-delivery), password $(setting RABBITMQ_PASSWORD message-delivery))"
