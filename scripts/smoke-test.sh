#!/usr/bin/env bash
# End-to-end smoke test against the compose `full` stack (spec S15, AC-1, AC-2).
# Submits one Message to the BFF, then waits until MongoDB holds it as DELIVERED
# with the normalized phone numbers, and until the Subscriber log holds its
# CloudEvent (S9). Starts nothing: bring the stack up first (AGENTS.md).
# Needs curl, jq and docker compose.
#
# Usage: scripts/smoke-test.sh
#   SMOKE_TIMEOUT_SECONDS  how long each wait may take, checked between polls (default 30)
#   BFF_PORT               from the environment, else infra/.env (default 8080)
#
# Exit codes: 0 passed; 1 any check failed. The output names the failed step and
# never prints a phone number or Message text (S11).
set -euo pipefail
cd "$(dirname "$0")/.."

# Only BFF_PORT is read here. Sourcing infra/.env would replace shell exports
# (COMPOSE_PROJECT_NAME, APP_IMAGE_TAG) that compose itself keeps.
bff_port=${BFF_PORT:-}
if [ -z "$bff_port" ] && [ -f infra/.env ]; then
  bff_port=$(sed -n 's/^BFF_PORT=//p' infra/.env | tail -n 1)
fi
bff_url="http://localhost:${bff_port:-8080}"
# The submitter password (ADR-0006): the same default as compose when neither source sets it.
bff_password=${BFF_SUBMITTER_PASSWORD:-}
if [ -z "$bff_password" ] && [ -f infra/.env ]; then
  bff_password=$(sed -n 's/^BFF_SUBMITTER_PASSWORD=//p' infra/.env | tail -n 1)
fi
bff_password=${bff_password:-submitter}
timeout_seconds="${SMOKE_TIMEOUT_SECONDS:-30}"

fail() {
  echo "smoke test failed: $*" >&2
  exit 1
}

compose() {
  docker compose -f infra/docker-compose.yml "$@"
}

# Polls one check every second until it succeeds; fails when the timeout passes.
wait_for() {
  local description=$1
  shift
  local deadline=$((SECONDS + timeout_seconds))
  until "$@"; do
    if [ "$SECONDS" -ge "$deadline" ]; then
      fail "$description, not within ${timeout_seconds}s${last_status:+ (last status $last_status)}"
    fi
    sleep 1
  done
}

read_message_document() {
  # The Message ID is a UUID checked below, so it is safe inside the JavaScript string.
  compose exec -T mongodb mongosh --quiet message_delivery \
    --eval "JSON.stringify(db.messages.findOne({_id: '$message_id'}, {_id: 0, status: 1, attempts: 1, source: 1, destination: 1}))"
}

# Sets `document` and `last_status` from the stored Message. FAILED is not final:
# a later copy of the Message may still be DELIVERED (S6), so the wait keeps polling.
delivered() {
  document=$(read_message_document) || return 1
  last_status=$(jq -r '.status // "MISSING"' <<<"$document")
  [ "$last_status" = "DELIVERED" ]
}

cloud_event_logged() {
  # Structured console logs (prod profile): each line is JSON, and the CloudEvent is the message field.
  local found
  # No --since: Docker stamps lines with the VM clock, and comparing that with this host clock
  # misses the line when they differ. The Message ID is unique per run, so no window is needed.
  found=$(compose logs --no-color --no-log-prefix subscriber-service \
    | jq -Rr --arg id "$message_id" \
      'fromjson? | .message? // empty | fromjson? | select(.specversion == "1.0" and .id == $id) | .id' \
    | grep -x "$message_id" || true)
  [ -n "$found" ]
}

submission='{"source":"(11) 99999-8888","destination":"(21) 98888-7777","originalText":"Olá, smoke test","translatedText":"Hello"}'
submit_response=$(curl --silent --show-error --write-out '\n%{http_code}' \
  --request POST "$bff_url/api/messages" \
  --user "submitter:$bff_password" \
  --header 'content-type: application/json' \
  --data "$submission") || fail "BFF not reachable at $bff_url (is the compose stack up?)"
status_code=$(tail -n 1 <<<"$submit_response")
response_body=$(sed '$d' <<<"$submit_response")
[ "$status_code" = "202" ] || fail "POST /api/messages answered $status_code, expected 202: $response_body"
message_id=$(jq -r '.messageId // empty' <<<"$response_body" 2>/dev/null) \
  || fail "202 body is not JSON: $response_body"
if ! [[ "$message_id" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]]; then
  fail "202 body has no Message ID UUID: $response_body"
fi
echo "Submitted Message $message_id (202)"

wait_for "Message $message_id not DELIVERED in MongoDB" delivered

if [ "$(jq -r '.source' <<<"$document")" != "+5511999998888" ] \
  || [ "$(jq -r '.destination' <<<"$document")" != "+5521988887777" ]; then
  fail "stored phone numbers of Message $message_id are not normalized to E.164 (AC-2)"
fi
echo "Message $message_id stored DELIVERED, attempts $(jq -r '.attempts' <<<"$document"), phones normalized"

wait_for "Subscriber log has no CloudEvent with id $message_id" cloud_event_logged
echo "Smoke test passed: Subscriber logged CloudEvent id $message_id"
