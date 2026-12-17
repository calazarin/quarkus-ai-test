#!/usr/bin/env bash
# End-to-end smoke test against the kind cluster (spec S18). Same checks as scripts/smoke-test.sh
# (spec S15, AC-1, AC-2): submits one Message to the BFF, then waits until MongoDB holds it as
# DELIVERED with normalized phone numbers, and until the Subscriber log holds its CloudEvent (S9).
# Starts nothing: deploy first with scripts/k8s-deploy.sh. Needs curl, jq and kubectl.
#
# Usage: scripts/k8s-smoke-test.sh
#   SMOKE_TIMEOUT_SECONDS  how long each wait may take, checked between polls (default 30)
#   BFF_LOCAL_PORT         local port for the port-forward to the BFF (default 18080)
#   K8S_NAMESPACE          namespace (default message-delivery)
#
# Exit codes: 0 passed; 1 any check failed. The output names the failed step and
# never prints a phone number or Message text (S11).
set -euo pipefail
cd "$(dirname "$0")/.."

namespace=${K8S_NAMESPACE:-message-delivery}
local_port=${BFF_LOCAL_PORT:-18080}
timeout_seconds="${SMOKE_TIMEOUT_SECONDS:-30}"
bff_url="http://localhost:$local_port"
port_forward_pid=

fail() {
  echo "k8s smoke test failed: $*" >&2
  exit 1
}

cleanup() {
  if [ -n "$port_forward_pid" ]; then
    kill "$port_forward_pid" 2>/dev/null || true
  fi
}
trap cleanup EXIT

kubectl -n "$namespace" port-forward svc/bff "$local_port:8080" >/dev/null 2>&1 &
port_forward_pid=$!
ready=
for _ in $(seq 1 30); do
  if curl --silent --fail --output /dev/null "$bff_url/q/health/live"; then
    ready=1
    break
  fi
  sleep 1
done
[ -n "$ready" ] || fail "BFF not reachable through port-forward on $bff_url (is the cluster deployed?)"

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
  kubectl -n "$namespace" exec mongodb-0 -- mongosh --quiet message_delivery \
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
  found=$(kubectl -n "$namespace" logs deploy/subscriber-service \
    | jq -Rr --arg id "$message_id" \
      'fromjson? | .message? // empty | fromjson? | select(.specversion == "1.0" and .id == $id) | .id' \
    | grep -x "$message_id" || true)
  [ -n "$found" ]
}

submission='{"source":"(11) 99999-8888","destination":"(21) 98888-7777","originalText":"Olá, k8s smoke test","translatedText":"Hello"}'
submit_response=$(curl --silent --show-error --write-out '\n%{http_code}' \
  --request POST "$bff_url/api/messages" \
  --header 'content-type: application/json' \
  --data "$submission") || fail "POST to BFF at $bff_url failed"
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
