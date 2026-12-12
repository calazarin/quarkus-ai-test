#!/usr/bin/env bash
# Redrives Dead-lettered messages: moves them from messages.dlq back to the
# Processor's queue, so the Processor delivers them again (spec S17). Run it
# against the compose stack, with the Processor up (it declares the queue) and
# MongoDB reachable; otherwise the Messages go back to the DLQ, untouched.
#
# Usage: scripts/redrive-dlq.sh [count]
#   count  at most this many messages; default: every message in the DLQ when the script starts.
#
# Each message is peeked (requeued), published to the messages exchange with
# its properties, and only then removed from the DLQ. A crash between publish and
# removal leaves a copy in both places, which the at-least-once Delivery accepts.
# Do not run two redrives at once, and do not let anything else consume messages.dlq.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -f infra/.env ]; then
  set -a
  . infra/.env
  set +a
fi

api_base="${RABBITMQ_MANAGEMENT_URL:-http://localhost:${RABBITMQ_UI_PORT:-15672}}/api"
user="${RABBITMQ_USERNAME:-message-delivery}"
password="${RABBITMQ_PASSWORD:-message-delivery}"
vhost="%2F"
dead_letter_queue="messages.dlq"
exchange="messages"
routing_key="message.submitted"
queue="message-processor.messages"

api() {
  curl --silent --show-error --fail-with-body --user "$user:$password" \
    --header 'content-type: application/json' "$@"
}

# Takes the first message off the DLQ: ack_requeue_true keeps it there, ack_requeue_false removes it.
get_first() {
  api --request POST "$api_base/queues/$vhost/$dead_letter_queue/get" \
    --data "{\"count\":1,\"ackmode\":\"$1\",\"encoding\":\"base64\"}"
}

dlq_depth() {
  api "$api_base/queues/$vhost/$dead_letter_queue" | jq -r '.messages // 0'
}

requested="${1:-}"
if [ -n "$requested" ] && ! [[ "$requested" =~ ^[0-9]+$ ]]; then
  echo "usage: $0 [count]" >&2
  exit 2
fi

depth=$(dlq_depth)
count=$depth
if [ -n "$requested" ] && [ "$requested" -lt "$depth" ]; then
  count=$requested
fi
echo "Redriving $count of $depth dead-lettered message(s) to $queue"

redriven=0
for ((i = 0; i < count; i++)); do
  peeked=$(get_first ack_requeue_true)
  if [ "$(jq length <<<"$peeked")" -eq 0 ]; then
    break
  fi
  payload=$(jq -r '.[0].payload' <<<"$peeked")
  # A redrive is a new Delivery: the Attempts of the earlier one, which the Processor keeps in x-attempts, do not count.
  properties=$(jq -c '.[0].properties | del(.headers["x-attempts"])' <<<"$peeked")

  publish=$(jq -n --arg key "$routing_key" --arg payload "$payload" --argjson properties "$properties" \
    '{properties: $properties, routing_key: $key, payload: $payload, payload_encoding: "base64"}')
  routed=$(api --request POST "$api_base/exchanges/$vhost/$exchange/publish" --data "$publish" | jq -r '.routed')
  if [ "$routed" != "true" ]; then
    echo "error: $exchange did not route the message to $queue (is the Processor up?); it stays in $dead_letter_queue" >&2
    exit 1
  fi

  get_first ack_requeue_false > /dev/null
  redriven=$((redriven + 1))
done

# The DLQ depth comes from RabbitMQ's statistics, which lag by several seconds, so it is not reported here.
echo "Redriven $redriven message(s) from $dead_letter_queue"
