# Specs — Message Delivery

Contracts each component must satisfy. Roadmap items point to the section IDs below (`S1`…`S15`). Terms follow [GLOSSARY.md](../GLOSSARY.md). Architecture rationale lives in [design.md](design.md).

---

## S1. Message model

| Field | Type | Required | Notes |
|---|---|---|---|
| `messageId` | string (UUID v4) | yes after Submission | Assigned by the BFF and never changes |
| `source` | string (E.164) | yes | See S2 |
| `destination` | string (E.164) | yes | See S2 |
| `originalText` | string | yes | See S3 |
| `translatedText` | string | no | Omitted when absent (never `null` or `""` downstream of the BFF) |
| `submittedAt` | string (ISO-8601 UTC instant) | yes after Submission | Set by the BFF |

The same field names (camelCase) are used on every hop: the HTTP API, the AMQP body, the MongoDB document (with `_id` = `messageId`) and the Subscriber request.

## S2. Phone numbers

- Accepted input: any string that becomes a valid number once spaces, `(`, `)`, `-` and `.` are stripped. An optional leading `+55` or `55` may appear. Examples: `(11) 99999-8888`, `11 999998888`, `+55 11 99999-8888`, `5511999998888`.
- Normalized form: `+55` + DDD (2 digits) + `9` + 8 digits. Regex `^\+55[1-9][1-9]9\d{8}$`.
- The DDD must belong to the ANATEL list of 67 area codes: 11–19, 21, 22, 24, 27, 28, 31–35, 37, 38, 41–46, 47–49, 51, 53–55, 61–69, 71, 73–75, 77, 79, 81–89, 91–99.
- Landlines, non-Brazilian numbers and unknown DDDs are rejected.
- Source may equal Destination.
- The BFF validates and normalizes; it is the only place that does. Downstream services trust the E.164 form.
- Masking for logs: keep `+55`, the DDD and the first digit, mask 4, keep the last 4. `+5511999998888` → `+55119****8888`. Every service's masking function masks entirely any value that is not 14 characters starting with `+55`, such as rejected or unvalidated input.

**Tests**: table-driven over valid loose formats, each invalid DDD class, landline, wrong length, letters, empty.

## S3. Text rules

- `originalText`: required. After trim, 1–1000 characters (Unicode code points).
- `translatedText`: optional. `null`, a missing field, or blank after trim all mean absent. When present, 1–1000 characters after trim.
- Trim removes leading and trailing whitespace, including non-breaking spaces (U+00A0, U+2007, U+202F). Text made only of these is blank.
- A text containing an unpaired UTF-16 surrogate is invalid.
- Equal original and translated texts are allowed.

## S4. BFF API

`POST /api/messages`, `Content-Type: application/json`

Request:
```json
{ "source": "(11) 99999-8888", "destination": "21988887777", "originalText": "Olá", "translatedText": "Hello" }
```

Responses:

| Status | When | Body |
|---|---|---|
| `202 Accepted` | Valid, published and confirmed by the broker | `{ "messageId": "<uuid>" }` |
| `400 Bad Request` | Validation failed | `{ "errors": [ { "field": "source", "message": "…" } ] }`, one entry per invalid field |
| `503 Service Unavailable` | Broker unreachable, publish nacked, or confirm timeout (default 5 s) | `{ "error": "broker_unavailable" }` |

- Unknown JSON fields are ignored. Malformed JSON, a missing body, a body that is not a JSON object, or a field holding an object or array gives `400` with a single `field: "body"` entry. Numbers and booleans are read as text and then validated.
- Other HTTP failures (e.g. `405`, `415`) keep the framework's response.
- Exception-to-response mapping happens in one exception mapper per service.
- A `503` means the broker did not confirm, not that the Message was certainly not published: a publish still in flight or waiting for the connection may reach the broker later. Submitting again creates a new Message ID.
- Config: `bff.publish.confirm-timeout=5s`.

**Tests**: `@QuarkusTest` with RabbitMQ Dev Service. Cases: 202 publishes the normalized message, 400 per rule, 503 when the channel is down.

## S5. Broker message (AMQP)

- Exchange `messages`, routing key `message.submitted`, `content_type=application/json`, `delivery_mode=2`, `message_id=<messageId>`.
- Body: the S1 Message as JSON (normalized).
- Headers: W3C `traceparent` / `tracestate`, added by OTel instrumentation.
- Topology: see design §3.

## S6. Message Processor

Incoming channel `messages-in`, queue `message-processor.messages`, prefetch 10, `failure-strategy=reject`. The channel declares the topology of design §3. The body is read from its bytes, whatever the AMQP properties claim.

A usable body is a single JSON object holding the S1 fields: `messageId` a UUID v4 in its 36-character form; `source`, `destination` and `originalText` non-blank strings; `submittedAt` an ISO-8601 instant; `translatedText` a string, where missing, `null` or blank mean absent. Here blank means empty or only Java whitespace: the wider trim rule of S3 is applied by the BFF alone. Unknown fields are ignored. Phones and texts are not re-validated against S2 and S3.

For each message:
1. Parse the body. If it is unparseable or fails the S1 invariants: log at ERROR, then reject. It goes to the DLQ without being recorded. The log line never quotes the body; its `messageId` is the AMQP `message_id` property when that is a UUID, and empty otherwise.
2. Upsert into MongoDB (S7). Insert with `status=RECEIVED`, `attempts=0`, `receivedAt=now`. If the document already exists, leave the fields untouched. If the Message cannot be stored (such as an instant beyond what a BSON date holds) or MongoDB does not confirm the write: log at ERROR, then reject. The Message goes to the DLQ for manual redrive; it is not requeued, since ADR-0001 rejects requeue loops. So during a MongoDB outage longer than the waits below, consumed Messages are dead-lettered unrecorded. The log line and the rejection name the kind of failure and the MongoDB error code only, because the driver's report can quote the Message. The wait before giving up is bounded by `quarkus.mongodb.server-selection-timeout=30s` and `quarkus.mongodb.read-timeout=10s`. A write whose answer was lost may still have been applied.
3. Deliver to the Subscriber (S8). Each Attempt is one HTTP call, made when the Message is consumed:
   - One Attempt waits at most `processor.delivery.timeout=2000` ms (milliseconds), for connect and for the answer.
   - Retry (ADR-0005): after a retryable failure, while fewer than 4 Attempts have been made (`processor.delivery.max-retries=3`), the Processor publishes a copy of the Message to the retry exchange `processor.retry.exchange` (`messages.retry`), with routing key `processor.retry.queue-prefix` + the base delay (`message-processor.retry-1000`, `-2000`, `-4000`). The base delay after Attempt *n* is `processor.delivery.backoff` (1000 ms) × `processor.delivery.backoff-factor` (2)^(*n*−1). The copy's time-to-live is that delay plus a random 0 to `processor.delivery.jitter` (200 ms). The queue dead-letters it back to the `messages` exchange with routing key `message.submitted`, so the Processor consumes it again after the wait. A Message in backoff is a copy in a broker queue, not a waiting thread or an unacknowledged message.
   - The copy carries the Attempts made so far in the AMQP header `x-attempts` (an integer). A Message without that header has made no Attempt, so a copy from the submission or a redrive starts a new Delivery at Attempt 1.
   - The Message is acknowledged only once the broker has confirmed the copy (publisher confirms). If the copy cannot be published or confirmed, the Delivery is abandoned as in step 5, with the reason logged at ERROR.
   - Retry on 5xx, timeouts and connection errors. A 4xx, or any answer that is neither 2xx nor 5xx, is final after one Attempt.
   - Each Attempt is counted. The count is written with the final status (`attempts` incremented by the Attempts of this Delivery, the `x-attempts` count included), not after every Attempt. The count travels with the copies, so a crash between Attempts loses nothing. A redelivered copy may repeat an Attempt, as at-least-once allows.
   - The Message stays RECEIVED while it waits, and is recorded only once, by its first copy (S7).
4. On 2xx: set `status=DELIVERED`, `deliveredAt=now` and add the Attempts to `attempts`; then ack. A redelivered copy of a Message already DELIVERED does the same.
5. On abort or exhausted retries: set `status=FAILED` and add the Attempts to `attempts`, unless the Message is already DELIVERED (another copy reached the Subscriber, and it stays DELIVERED); then reject (`requeue=false`).
6. A status that MongoDB does not confirm, or a DELIVERED update that matches no document, is logged at ERROR and the broker message is rejected. The Message goes to the DLQ with its status as it was (RECEIVED after a failed DELIVERED update). The Subscriber may already have it; at-least-once allows the duplicate that a redrive can then cause.

Messages are handled concurrently up to the prefetch, in no particular order. Recording (step 2) and the status updates run on the worker pool. Attempts and retry copies wait in the broker, so no thread is held while a Message waits between Attempts.

The Subscriber base URL is `quarkus.rest-client.subscriber.url` (compose: `http://subscriber-service:8082`; tests: the WireMock Dev Service). The REST client does not throw on error statuses: every answer reaches the classification above.

The Processor declares the retry exchange and its queues at start-up, before it consumes (design §3). It does not start if the broker refuses them.

**Tests**: `@QuarkusTest` with RabbitMQ + Mongo Dev Services and WireMock for the Subscriber. Cases:
- The retry queues for the base delays 1000, 2000 and 4000 ms exist once the Processor starts.
- 202 gives DELIVERED, attempts=1, acked; the body is the S8 Message, without `translatedText` when absent.
- 503 ×4 gives FAILED, attempts=4, message in DLQ, after at least 7 seconds (the three waits).
- 400 gives FAILED, attempts=1, DLQ, no retry.
- A timeout, then 202 gives DELIVERED, attempts=2.
- Redelivered duplicate gives 1 document.
- A DELIVERED update that MongoDB refuses gives an ERROR with the messageId and no content, and the Message goes to the DLQ.
- With one worker thread, a Message waiting between Attempts does not stop the next Message from being delivered.
- Malformed body goes to the DLQ with no document.

## S7. MongoDB document

Database `message_delivery`, collection `messages`. The shape is in design §4.

- `_id` = `messageId`.
- `status` ∈ `RECEIVED | DELIVERED | FAILED`.
- `attempts` is an int.
- `submittedAt`, `receivedAt` and `deliveredAt` are BSON dates (millisecond precision); `deliveredAt` only when DELIVERED.
- `translatedText` is omitted when absent.
- Index `{status: 1, receivedAt: -1}`, created when the Processor starts; it does not start if MongoDB cannot be reached, so that nothing is consumed against a store that was never there.
- The server is `quarkus.mongodb.connection-string` (compose: `mongodb://mongodb:27017`); unset in dev and test, where Dev Services start one.

**Tests**: with the MongoDB Dev Service: document shape, absent `translatedText`, a redelivery leaves the document untouched, a refused write dead-letters the Message without its content reaching the logs, the index exists.

## S8. Subscriber endpoint

`POST /api/messages`, body = S1 Message JSON.

| Status | When |
|---|---|
| `202 Accepted` | Message parsed. CloudEvent logged (S9). |
| `400 Bad Request` | Malformed JSON or missing required fields |
| injected `4xx`/`5xx` or delay | Failure injection (S10) |

Duplicates (same `messageId`) are accepted and logged again.

## S9. CloudEvent (built in Subscriber only)

One INFO log line per accepted Delivery, whose message is the structured-mode JSON envelope ([CloudEvents 1.0](https://github.com/cloudevents/spec)). Built with the CloudEvents Java SDK (`cloudevents-core` + `cloudevents-json-jackson`).

```json
{
  "specversion": "1.0",
  "id": "<messageId>",
  "source": "/message-processor",
  "type": "br.com.lazarin.message.received",
  "subject": "+55219****7777",
  "time": "2026-12-01T12:00:00.170Z",
  "datacontenttype": "application/json",
  "data": {
    "messageId": "<messageId>",
    "source": "+55119****8888",
    "destination": "+55219****7777",
    "originalText": "Olá",
    "translatedText": "Hello",
    "submittedAt": "2026-12-01T12:00:00Z"
  }
}
```

- `time` is the time of receipt.
- Phones are masked in both `subject` and `data`.
- Building the envelope is the job of one module (`CloudEventLogger`); nothing else knows about CloudEvents. See [ADR-0002](adr/0002-cloudevents-only-in-subscriber.md).

**Tests**: unit test that the envelope has the exact attributes, masked phones, and omits absent `translatedText`.

## S10. Failure injection (Subscriber)

| Key | Values | Default |
|---|---|---|
| `subscriber.fail-mode` | `none`, `4xx` (answers 400), `5xx` (answers 503), `timeout` (sleeps `subscriber.fail-delay`, default 5 s, then 202) | `none` |
| `subscriber.fail-rate` | 0.0–1.0, the probability that a request is affected | `1.0` |

Applied before the CloudEvent is logged, and only to requests that carry a usable Message: unusable bodies still answer `400`. An affected Delivery is still logged as received, and each injected failure logs at WARN with `messageId`. An unknown `fail-mode`, a `fail-rate` outside 0.0–1.0, or a negative `fail-delay` stops the service at startup.

**Tests**: each mode through the endpoint (status, CloudEvent present or absent, WARN with `messageId`), `timeout` delays before the CloudEvent, rate 0.0 affects nothing, a partial rate affects only some requests, unusable bodies are not affected, invalid values are rejected.

## S11. Logging and PII

- Every service logs these events with `messageId` in the MDC:
  - Submission accepted or rejected (BFF). Accepted means published and confirmed; the line shows both numbers masked. A rejected Submission never became a Message, so its line has no `messageId`; it names the invalid fields only
  - publish confirmed or failed (BFF), a failure with its cause
  - received with source and destination masked, each Attempt with outcome, delivered, failed (Processor). An Attempt that is retried or accepted logs at WARN or INFO; a Delivery that is abandoned logs once at ERROR, with the Attempts and the failure
  - received, CloudEvent, injected failure (Subscriber)
- Production mode: JSON console logs + OTel log export. Dev mode: human-readable console.
- Phones are always masked in logs (S2). Texts are logged only inside the Subscriber CloudEvent.
- Exactly one masking function per service. A unit test asserts that no raw E.164 pattern reaches the log output of an integration test.

## S12. Observability

- Extensions: `quarkus-opentelemetry`, `quarkus-micrometer-opentelemetry`; `quarkus-observability-devservices-lgtm` for dev and test only.
- `quarkus.application.name` = service name, in each service. `quarkus.otel.logs.enabled=true` and the OTLP endpoint `quarkus.otel.exporter.otlp.endpoint` (`%prod`: `http://otel-collector:4317`) are shared by all services, in `infra/quarkus-shared/META-INF/microprofile-config.properties`.
- Trace propagation BFF → AMQP → Processor → Subscriber must give a single trace ID across all four spans.
- Collector config `infra/otel-collector/config.yaml`: receivers `otlp`; exporters `elasticsearch` (logs), `prometheus` (metrics, scraped by Prometheus), `otlp/tempo` (traces).
- Grafana: provisioned datasources (Prometheus, Tempo, with trace-to-logs links disabled for Elastic) and dashboards:
  - `bff.json`: HTTP server RED, AMQP publish rate, confirm latency, JVM
  - `message-processor.json`: consume rate, Delivery attempts/outcomes, retry counts, Mongo ops, HTTP client latency, JVM
  - `subscriber-service.json`: HTTP server RED, injected failures, JVM
- Kibana: data view on the logs index; "Message pipeline" dashboard with a log stream filtered by `messageId`, error count per service, and Delivery outcome counts. Saved objects live in `infra/kibana/saved-objects.ndjson` and the one-shot `kibana-init` service imports them (`overwrite=true`) once Kibana is healthy, in profiles `infra` and `full`.

## S13. Front end (Next.js)

- Single page with the form (S1 input fields). Translated text is visibly optional.
- Submits through a Server Action that calls the BFF at `BFF_URL` (server-only env var, required, may carry a path prefix; `frontend/.env.development` sets `http://localhost:8080` for `next dev`). The browser never calls the BFF. The call times out after `BFF_TIMEOUT_MS` (positive whole number, default 10000, longer than the BFF's confirm timeout).
- Phone fields are masked as they are typed: only digits are kept (at most 11), and the field shows `(DD) 9XXXX-XXXX`, so the person need not type the parentheses, space or hyphen. A `55` country code is dropped only when the input has more than 11 digits (S2). The BFF receives the masked text, and still validates it.
- Light client validation mirrors S2 and S3 for UX. It checks the shape of a phone number but not whether the DDD is on the ANATEL list, which only the BFF knows. BFF errors (`400`) are mapped to field messages; an error about no form field (`body`) shows in a banner.
- `503` shows a "try again" banner, and so does any other answer without a usable result: BFF unreachable, timeout, other status. The input stays in the form after any failure, including a failure of the Server Action call itself (front end unreachable, misconfiguration), which shows the same banner. The form needs JavaScript.
- On `202`, shows the Message ID with a copy button and resets the form.
- Phone numbers and texts never reach the front end's logs; the dev server's logging of Server Action arguments is off.
- Tracing (`src/instrumentation.ts`, `src/tracing.ts`): the OTel Node SDK exports traces over OTLP gRPC to `OTEL_EXPORTER_OTLP_ENDPOINT` (compose sets the Collector, `http://otel-collector:4317`). Without that variable nothing starts, so `next dev` runs without a Collector. Every BFF call sends `traceparent` of the active span. A failed call's log line carries the trace ID (`none` without tracing). Traces only: metrics and logs of the front end are not exported.

**Tests**: unit tests of the client checks and of the BFF response mapping (against a local fake BFF), run with `npm test`; one Playwright happy path (M4.4, `npm run test:e2e` against a running stack, `frontend/e2e/`).

## S14. Build and runtime

- Gradle Groovy DSL multi-project. Root `settings.gradle` includes the three services. The convention plugin `buildSrc/src/main/groovy/message-delivery.quarkus-service.gradle` sets the Java 25 toolchain and Quarkus platform BOM; versions live in `gradle/libs.versions.toml`.
- Each service: `quarkus-container-image-docker` (added by the convention plugin) building the single shared `infra/docker/Dockerfile.jvm` (base `ubi10/openjdk-25-runtime`), image `message-delivery/<service>:<version>`. Build images with `./gradlew build -Dquarkus.container-image.build=true`.
- Each service has a fixed HTTP port in its `application.properties` (see the port list below), the same in dev mode and inside containers; tests use a random port.
- Every service is built, deployed and scaled independently: the Dockerfile is a shared recipe, but each service is its own image. In compose, of the application services only the front end and the BFF publish host ports; message-processor and subscriber-service are reachable only on the internal network, so they can be scaled (`docker compose up --scale message-processor=3`). Multiple processors share the queue as competing consumers.
- `infra/docker-compose.yml`:
  - Profile `full`: all services + infra. Compose runs prebuilt images `message-delivery/<service>:${APP_IMAGE_TAG}` (default `0.1.0-SNAPSHOT`; the front end is tagged the same), so parallel worktrees can use different tags. The Processor is ready only once its queue has been seen with a consumer, so the topology exists. Each application container has a health check (Quarkus: `/q/health/ready`; front end: `HEALTHCHECK` in its Dockerfile), and `depends_on: condition: service_healthy` orders startup: subscriber-service, then message-processor (also after RabbitMQ and MongoDB), bff (after RabbitMQ and message-processor, which declares the queue), frontend (after bff, with `BFF_URL=http://bff:8080`).
  - Profile `infra`: only RabbitMQ (management image), MongoDB and, from M3.2, observability. Data lives in named volumes.
  - Local-only security: default RabbitMQ credentials (`RABBITMQ_USERNAME`/`RABBITMQ_PASSWORD`, the same names the Quarkus RabbitMQ connector reads) and MongoDB without authentication.
  - Infrastructure ports (RabbitMQ, MongoDB, later the observability UIs) are published on `127.0.0.1` only, so tools on the developer's machine can reach them but the network cannot. They are overridable via `infra/.env` (template: `infra/.env.example`, which lists every override).
  - Requires Docker Engine 25+ (health check `start_interval`).
  - Health checks on RabbitMQ, Mongo and Elasticsearch, with `depends_on: condition: service_healthy`.
- Dev Services configured so `quarkusDev` needs no manual infra (RabbitMQ exchanges and queues pre-declared via `quarkus.rabbitmq.devservices.*`, defined once in `infra/quarkus-shared/`, under `%dev,test`).
- Ports: FE 3000, BFF 8080, Processor 8081 (internal only), Subscriber 8082 (internal only), RabbitMQ 5672/15672, Mongo 27017, Grafana 3001, Kibana 5601, Prometheus 9090, Elasticsearch 9200.

## S15. Testing

| Level | Scope | Tooling |
|---|---|---|
| Unit | Phone normalization, text rules, masking, CloudEvent building, delivery outcome classification | JUnit 5, AssertJ |
| Integration | Each service with real RabbitMQ/Mongo via Dev Services, Subscriber via WireMock | `@QuarkusTest`, Quarkus WireMock |
| End-to-end smoke | Compose stack: POST to BFF, poll Mongo for DELIVERED, assert the Subscriber log contains a CloudEvent with that `id` | Script or JUnit test run against compose |
| UI | Happy path through the form | Playwright |

Per roadmap item:
- Unit and integration tests for the touched spec sections are required. Integration tests need Docker, because Dev Services start real RabbitMQ and MongoDB containers.
- From M0.5 on, the compose stack must start with all health checks passing.
- From M4.1 on, the end-to-end smoke test must also pass. It is `scripts/smoke-test.sh`, run against the running compose `full` stack (it starts nothing); each wait stops once `SMOKE_TIMEOUT_SECONDS` (default 30) has passed, checked between polls.

- From M4.2 on, the failure scenarios must also pass against the same stack: `scripts/failure-scenarios.sh` (AC-3, AC-4, AC-5, and the BFF's recovery after a broker outage). It changes the Subscriber's fail mode (S10) and restores it to `none` on exit.

Every PRD acceptance criterion (AC-1…AC-9) is covered by at least one automated test or a documented manual check in M4. The check for each criterion, and the last run that passed it, is in [acceptance.md](acceptance.md).

## S16. Message status query (Processor)

`GET /api/messages/{messageId}` on the Processor, port 8081. The Processor has no published port in compose; other services reach it as `message-processor:8081` on the compose network. The BFF does not proxy it yet.

| Status | When | Body |
|---|---|---|
| `200 OK` | A document of this Message exists (S7) | `{ "messageId", "status", "attempts", "submittedAt", "receivedAt", "deliveredAt" }` |
| `404 Not Found` | No document has this Message ID, or the path segment is not a UUID | `{ "error": "not_found" }` |
| `503 Service Unavailable` | MongoDB did not answer the read within the waits of S6 | `{ "error": "store_unavailable" }` |

- `status`, `attempts` and the instants are the S7 fields. Instants are ISO-8601 UTC at millisecond precision. `deliveredAt` is present only when `status` is `DELIVERED`.
- The body never carries a phone number or the text of a Message (S11). Status is for tracking; the Subscriber's CloudEvent (S9) stays the only record of the content.
- A Message the broker has delivered to the Processor but not yet recorded answers `404` until it is recorded (S6).
- A `503` is logged at WARN with the `messageId` and the cause (S11). Nothing else is logged for a query.

**Tests**: with the MongoDB Dev Service: `200` with the right fields for RECEIVED (no `deliveredAt`), DELIVERED and FAILED; `404` for an unknown ID and for a malformed one; no phone or text in the body; `503` body and its WARN line, through the exception mapper.

## S17. DLQ redrive (operator script)

`scripts/redrive-dlq.sh [count]` moves Dead-lettered messages from `messages.dlq` back to the Processor's queue: each one is published to the `messages` exchange with routing key `message.submitted` and removed from the DLQ. The Processor then makes another Delivery (S6), which may deliver it again.

- Target: the compose stack, through the RabbitMQ management API. The URL is `RABBITMQ_MANAGEMENT_URL` (default `http://localhost:${RABBITMQ_UI_PORT:-15672}`). The credentials are `RABBITMQ_USERNAME` and `RABBITMQ_PASSWORD`. The script reads `infra/.env` when it exists.
- Without `count`, the script takes the messages counted in `messages.dlq` when it starts. With `count`, it takes at most that many. The count comes from RabbitMQ statistics, which can lag by several seconds, so a message that just arrived may wait for the next run.
- Each message is taken with its AMQP properties (`message_id`, headers such as `x-death`, `delivery_mode`, `content_type`) and its body, unchanged, except that the `x-attempts` header (S6 step 3) is removed: a redrive is a new Delivery. It is published first, and removed from the DLQ only after RabbitMQ reports it routed. A publish that is not routed stops the run with exit `1`, and that message stays in the DLQ.
- A redriven Message that fails again goes back to the DLQ: an unusable body (S6 step 1), a Message that still cannot be recorded (S6 step 2), or a Delivery that is abandoned again. Run the script again after the cause is fixed.
- The script never reads a body into its output and never prints a phone number or Message text (S11).
- Delivery is at-least-once. A crash between publish and removal leaves the message in both places, and the next Delivery may send it to the Subscriber twice (design §2.3).
- Preconditions: the Processor is up, so that `message-processor.messages` and its binding exist; nothing else consumes `messages.dlq`; one run at a time. Exit codes: `0` done, `1` a publish was not routed or the management API failed, `2` a count that is not a whole number.

**Tests**: by hand against the compose RabbitMQ, not in CI. Checked: a redrive of every message with the properties kept; a redrive with a `count` smaller than the DLQ; an unrouted publish (queue unbound) that exits `1` and leaves the message in the DLQ; a bad argument that exits `2`.

## S18. Kubernetes deployment (local)

A local deployment of the whole system to a Kubernetes cluster, for study. It is not a production deployment: there is no Ingress, no observability stack, and the credentials are the local defaults (ADR-0006).

- Manifests in `infra/k8s/`, a kustomize base (`kubectl apply -k infra/k8s`), namespace `message-delivery`. No Helm.
- Workloads: RabbitMQ and MongoDB as StatefulSets with a 1 Gi volume each; `subscriber-service` (1 replica), `message-processor` (2 replicas, competing consumers), `bff` (1), `frontend` (1) as Deployments. Services are ClusterIP; names and ports match compose (S14), so the same hostnames work: `rabbitmq:5672`, `mongodb:27017`, `subscriber-service:8082`, `message-processor:8081`, `bff:8080`, `frontend:3000`.
- Images are `message-delivery/<service>:<tag>` as in compose. The base uses `0.1.0-SNAPSHOT`; set the tag with a kustomize overlay, the same way as `APP_IMAGE_TAG`. `imagePullPolicy: IfNotPresent`, so images loaded into the cluster are used.
- Start-up order replaces compose's `depends_on` with init containers (busybox `nc` and `wget`): the processor waits for RabbitMQ, MongoDB and the Subscriber's readiness; the BFF waits for RabbitMQ and the Processor's readiness (the Processor declares the queue, design §3); the front end waits for the BFF's readiness.
- Probes: `/q/health/live` and `/q/health/ready` on the Quarkus services; `/` on the front end; `rabbitmq-diagnostics` and `mongosh ping` on the brokers, as in compose.
- Configuration by environment variables, the same names as compose: `RABBITMQ_HOST`, `RABBITMQ_USERNAME`/`RABBITMQ_PASSWORD` (from Secret `rabbitmq-credentials`), `QUARKUS_MONGODB_CONNECTION_STRING`, `QUARKUS_REST_CLIENT_SUBSCRIBER_URL`, `BFF_URL`. Pods set `enableServiceLinks: false`, so the Service named `rabbitmq` does not inject a `RABBITMQ_PORT` variable that Quarkus would read.
- Telemetry is off in the cluster: the Quarkus services set `QUARKUS_OTEL_SDK_DISABLED=true`, and the front end has no `OTEL_EXPORTER_OTLP_ENDPOINT`, so it does not start tracing (S13). Traces, metrics and logs stay in compose.
- Access: the browser reaches only the front end, through `kubectl port-forward`. The BFF is reached through port-forward for the API only.
- Security: every pod runs as non-root (`runAsNonRoot`), with privilege escalation off and all capabilities dropped where the image allows it.

Scripts: `scripts/k8s-deploy.sh [service...]` builds, loads, applies and restarts the named services, then waits for every workload; `scripts/k8s-smoke-test.sh` runs the S15 end-to-end checks through a port-forward to the BFF, with the Mongo check through `kubectl exec` and the CloudEvent check through `kubectl logs`.

**Tests**: by hand against a local kind cluster, not in CI. Checked: all pods ready; one Submission to the BFF returns `202`, the Message is `DELIVERED` with 1 Attempt in MongoDB, and the Subscriber logs its CloudEvent (S9). `k8s-smoke-test.sh` passes after `k8s-deploy.sh subscriber-service` with a rebuilt image.
