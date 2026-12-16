#!/usr/bin/env bash
# Failure scenarios against the compose `full` stack (spec S15, S6, S10; AC-3, AC-4, AC-5).
# Each scenario submits Messages through the BFF and checks what the stack did with them in
# MongoDB (S7), the dead-letter queue (S6 step 5) and the BFF's answer (S4). Starts nothing:
# bring the stack up first (AGENTS.md). Needs curl, jq and docker compose.
#
# Usage: scripts/failure-scenarios.sh [scenario ...]
#   retries-5xx    AC-3: Subscriber answers 503; the Message makes 4 Attempts, ends FAILED, dead-lettered
#   no-retry-4xx   AC-4: Subscriber answers 400; the Message makes 1 Attempt, ends FAILED, dead-lettered
#   broker-down    AC-5: RabbitMQ stopped; the BFF answers 503, and publishing works again after restart
#   broker-flood   1100 Submissions during an outage, then publishing works again (connector inflight limit)
#   bff-restart-outage  BFF restarted while RabbitMQ is down, then publishing works again
#   default: all five, in that order
#
# The scenarios change the Subscriber's failure injection (S10) by recreating its container, and
# restore it to `none` on exit. The broker is stopped and started again, not removed: its queues
# and messages stay.
#
# Exit codes: 0 all checks passed; 1 a check failed; 2 bad usage. The output names the failed step
# and never prints a phone number or Message text (S11).
set -euo pipefail
cd "$(dirname "$0")/.."

# Only the ports are read here. Sourcing infra/.env would replace shell exports
# (COMPOSE_PROJECT_NAME, APP_IMAGE_TAG) that compose itself keeps.
env_value() {
  if [ -f infra/.env ]; then
    sed -n "s/^$1=//p" infra/.env | tail -n 1
  fi
}
bff_port=${BFF_PORT:-$(env_value BFF_PORT)}
bff_url="http://localhost:${bff_port:-8080}"
rabbit_ui_port=${RABBITMQ_UI_PORT:-$(env_value RABBITMQ_UI_PORT)}
rabbit_api="http://localhost:${rabbit_ui_port:-15672}/api"
rabbit_user="${RABBITMQ_USERNAME:-message-delivery}"
rabbit_password="${RABBITMQ_PASSWORD:-message-delivery}"
bff_password="${BFF_SUBMITTER_PASSWORD:-$(env_value BFF_SUBMITTER_PASSWORD)}"
bff_password="${bff_password:-submitter}"
timeout_seconds="${SCENARIO_TIMEOUT_SECONDS:-60}"

fail() {
  echo "failure scenario failed: $*" >&2
  exit 1
}

say() {
  echo "== $*"
}

compose() {
  docker compose -f infra/docker-compose.yml "$@"
}

# Sets the Subscriber's failure injection and recreates it with that setting (S10).
subscriber_fail_mode() {
  SUBSCRIBER_FAIL_MODE=$1 SUBSCRIBER_FAIL_RATE=1.0 compose up -d --wait --no-deps subscriber-service >/dev/null
}

restore_subscriber() {
  if [ "${subscriber_changed:-}" = "yes" ]; then
    subscriber_fail_mode none || echo "warning: could not restore subscriber-service to fail-mode none" >&2
    subscriber_changed=no
  fi
}
trap restore_subscriber EXIT

rabbit_get() {
  curl --silent --show-error --fail-with-body --user "$rabbit_user:$rabbit_password" "$@"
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

# Submits one valid Message. Sets `message_id` on success; the answer's code and body go to `last_code` and `last_body`.
submit() {
  local submission='{"source":"(11) 99999-8888","destination":"(21) 98888-7777","originalText":"Cenário de falha","translatedText":"Failure scenario"}'
  local response
  response=$(curl --silent --show-error --write-out '\n%{http_code}' \
    --request POST "$bff_url/api/messages" \
    --user "submitter:$bff_password" \
    --header 'content-type: application/json' \
    --data "$submission") || fail "BFF not reachable at $bff_url (is the compose stack up?)"
  last_code=$(tail -n 1 <<<"$response")
  last_body=$(sed '$d' <<<"$response")
  message_id=$(jq -r '.messageId // empty' <<<"$last_body" 2>/dev/null || true)
}

submit_accepted() {
  submit
  [ "$last_code" = "202" ] || fail "POST /api/messages answered $last_code, expected 202: $last_body"
  if ! [[ "$message_id" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]]; then
    fail "202 body has no Message ID UUID: $last_body"
  fi
  echo "Submitted Message $message_id (202)"
}

read_message_document() {
  # The Message ID is a UUID checked by the caller, so it is safe inside the JavaScript string.
  compose exec -T mongodb mongosh --quiet message_delivery \
    --eval "JSON.stringify(db.messages.findOne({_id: '$1'}, {_id: 0, status: 1, attempts: 1}))"
}

# Sets `document` and `last_status` from the stored Message, and returns 0 once its status is $2.
stored_with_status() {
  document=$(read_message_document "$1") || return 1
  last_status=$(jq -r '.status // "MISSING"' <<<"$document")
  [ "$last_status" = "$2" ]
}

# Counts the copies of the Message in messages.dlq. Peeks with ack_requeue_true, so the queue keeps its
# content, and matches the message_id property. The management API takes at most 1000 per peek, so a
# DLQ deeper than that is only partly seen. Sets `last_status` for the wait's report.
dead_lettered_copies() {
  local copies
  copies=$(rabbit_get --request POST "$rabbit_api/queues/%2F/messages.dlq/get" \
    --header 'content-type: application/json' \
    --data '{"count":1000,"ackmode":"ack_requeue_true","encoding":"auto","truncate":100}' \
    | jq --arg id "$1" '[.[] | select(.properties.message_id == $id)] | length') || return 1
  last_status="$copies copies in messages.dlq"
  [ "$copies" = "1" ]
}

# Waits for the Message to reach FAILED, then checks its Attempts and that it is dead-lettered once.
expect_failed_after_attempts() {
  local id=$1 attempts=$2
  wait_for "Message $id not FAILED in MongoDB" stored_with_status "$id" FAILED
  local stored_attempts
  stored_attempts=$(jq -r '.attempts' <<<"$document")
  [ "$stored_attempts" = "$attempts" ] \
    || fail "Message $id stored attempts $stored_attempts, expected $attempts"
  echo "Message $id stored FAILED, attempts $stored_attempts"
  wait_for "Message $id not in messages.dlq exactly once" dead_lettered_copies "$id"
  echo "Message $id is in messages.dlq (1 copy)"
}

scenario_retries_5xx() {
  say "AC-3: Subscriber answers 503 (fail-mode 5xx)"
  subscriber_changed=yes
  subscriber_fail_mode 5xx
  submit_accepted
  expect_failed_after_attempts "$message_id" 4
  echo "AC-3 passed"
}

scenario_no_retry_4xx() {
  say "AC-4: Subscriber answers 400 (fail-mode 4xx)"
  subscriber_changed=yes
  subscriber_fail_mode 4xx
  submit_accepted
  expect_failed_after_attempts "$message_id" 1
  echo "AC-4 passed"
}

scenario_broker_down() {
  say "AC-5: RabbitMQ stopped"
  subscriber_fail_mode none
  compose stop rabbitmq >/dev/null
  submit
  [ "$last_code" = "503" ] || fail "POST /api/messages with RabbitMQ stopped answered $last_code, expected 503: $last_body"
  [ "$(jq -r '.error' <<<"$last_body")" = "broker_unavailable" ] || fail "503 body is not broker_unavailable: $last_body"
  echo "Submission answered 503 broker_unavailable with RabbitMQ stopped"

  say "RabbitMQ started again"
  compose up -d --wait rabbitmq >/dev/null
  expect_publishing_recovers
  echo "AC-5 passed"
}

# Submits until the BFF answers 202 again, then waits for the Message to reach DELIVERED.
# The Processor and the BFF reconnect on their own: publishing must work again without a restart.
expect_publishing_recovers() {
  local deadline=$((SECONDS + timeout_seconds))
  until submit && [ "$last_code" = "202" ]; do
    if [ "$SECONDS" -ge "$deadline" ]; then
      fail "POST /api/messages still answers ${last_code:-no answer} ${timeout_seconds}s after RabbitMQ restart"
    fi
    sleep 1
  done
  echo "Submission answered 202 after RabbitMQ restart: $message_id"
  last_status=""
  wait_for "Message $message_id not DELIVERED in MongoDB" stored_with_status "$message_id" DELIVERED
  echo "Message $message_id stored DELIVERED after the outage"
}

# Connector trap (M4.2 notes, item 1): every Submission during an outage leaves a confirm pending. Over
# 1024 of them, the channel's inflight limit could stay full after recovery. 1100 outage Submissions, 100 at a time.
scenario_broker_flood() {
  say "BFF: 1100 Submissions during an outage (inflight limit 1024)"
  subscriber_fail_mode none
  compose stop rabbitmq >/dev/null
  local answers
  answers=$(seq 1100 | xargs -P 100 -I{} curl --silent --output /dev/null --write-out '%{http_code}\n' \
    --request POST "$bff_url/api/messages" --user "submitter:$bff_password" --header 'content-type: application/json' \
    --data '{"source":"(11) 99999-8888","destination":"(21) 98888-7777","originalText":"Inundação","translatedText":"Flood"}' \
    | sort | uniq -c)
  echo "$answers"
  grep -qx ' *1100 503' <<<"$answers" || fail "not every outage Submission answered 503: $answers"
  compose up -d --wait rabbitmq >/dev/null
  expect_publishing_recovers
  echo "broker-flood passed"
}

# Connector trap (M4.2 notes, item 2): the BFF starts while RabbitMQ is down, so its first publish fails.
scenario_bff_restart_outage() {
  say "BFF restarted while RabbitMQ is down"
  subscriber_fail_mode none
  compose stop rabbitmq >/dev/null
  compose up -d --no-deps bff >/dev/null
  # Not --wait: readiness follows the broker, so the BFF may report unhealthy here. Its liveness shows it listens; the publish check below decides.
  wait_for "BFF not listening at $bff_url" curl --silent --output /dev/null "$bff_url/q/health/live"
  submit
  [ "$last_code" = "503" ] || fail "POST /api/messages to a BFF started during the outage answered $last_code, expected 503"
  echo "Submission answered 503 with RabbitMQ down"
  compose up -d --wait rabbitmq >/dev/null
  expect_publishing_recovers
  echo "bff-restart-outage passed"
}

if [ "$#" -eq 0 ]; then
  set -- retries-5xx no-retry-4xx broker-down broker-flood bff-restart-outage
fi
for scenario in "$@"; do
  case "$scenario" in
    retries-5xx) scenario_retries_5xx ;;
    no-retry-4xx) scenario_no_retry_4xx ;;
    broker-down) scenario_broker_down ;;
    broker-flood) scenario_broker_flood ;;
    bff-restart-outage) scenario_bff_restart_outage ;;
    *) echo "usage: $0 [retries-5xx] [no-retry-4xx] [broker-down] [broker-flood] [bff-restart-outage]" >&2; exit 2 ;;
  esac
done
echo "Failure scenarios passed: $*"
