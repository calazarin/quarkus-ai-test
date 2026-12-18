# Design — Message Delivery

Related: [PRD](PRD.md) · [specs](specs.md) · [roadmap](roadmap.md) · [acceptance](acceptance.md) · [GLOSSARY](../GLOSSARY.md) · ADRs [0001](adr/0001-ack-after-delivery-retry-dlq.md), [0002](adr/0002-cloudevents-only-in-subscriber.md), [0003](adr/0003-split-observability-otel-collector.md)

## 1. Overview

```mermaid
flowchart LR
  user([Submitter]) --> fe[Next.js front end]
  fe -- "REST (server side)" --> bff[BFF<br/>Quarkus]
  bff -- "AMQP publish + confirm" --> rmq[(RabbitMQ<br/>exchange: messages)]
  rmq -- "consume<br/>queue: message-processor.messages" --> proc[Message Processor<br/>Quarkus]
  proc -- "upsert / update status" --> mongo[(MongoDB)]
  proc -- "REST POST /api/messages" --> sub[Subscriber Service<br/>Quarkus]
  rmq -. "dead-letter<br/>messages.dlx → messages.dlq" .-> dlq[(messages.dlq)]

  subgraph Observability
    otel[OTel Collector] --> es[(Elasticsearch)] --> kib[Kibana]
    otel --> prom[(Prometheus)] --> graf[Grafana]
    otel --> tempo[(Tempo)] --> graf
  end
  fe & bff & proc & sub -. OTLP .-> otel
```

| Component | Responsibility | Owns |
|---|---|---|
| Front end (Next.js) | Form UX, light validation, server-side call to the BFF, starts the trace | nothing persistent |
| BFF (Quarkus) | Authoritative validation and normalization, assigns Message ID, publishes with confirms | the public Submission API |
| RabbitMQ | Durable buffer between Submission and Delivery; dead-letter routing | exchange/queue topology |
| Message Processor (Quarkus) | Records Messages, delivers them, retries, acks/rejects | MongoDB `messages` collection |
| Subscriber Service (Quarkus) | Receives Deliveries, builds a CloudEvent and logs it; failure injection | nothing persistent |
| OTel Collector + backends | Route logs, metrics and traces to Elastic/Prometheus/Tempo | observability config |

## 2. Flows

### 2.1 Happy path

```mermaid
sequenceDiagram
  autonumber
  participant FE as Next.js
  participant BFF
  participant MQ as RabbitMQ
  participant P as Processor
  participant DB as MongoDB
  participant S as Subscriber
  FE->>BFF: POST /api/messages (raw form, traceparent)
  BFF->>BFF: validate + normalize, messageId = UUID
  BFF->>MQ: publish (messages / message.submitted, persistent)
  MQ-->>BFF: publisher confirm
  BFF-->>FE: 202 {messageId}
  MQ->>P: deliver (traceparent in headers)
  P->>DB: upsert _id=messageId, status=RECEIVED
  P->>S: POST /api/messages (attempt 1)
  S->>S: build CloudEvent, log it
  S-->>P: 202
  P->>DB: status=DELIVERED, deliveredAt, attempts += 1
  P->>MQ: ack
```

### 2.2 Failure path (retry then dead-letter)

Each Attempt is a consumption of the Message. A failed Attempt is followed by a copy on a retry queue, which holds it for the backoff and returns it to the Processor's queue. Nothing waits in the Processor ([ADR-0005](adr/0005-delayed-queue-retry.md)).

```mermaid
sequenceDiagram
  autonumber
  participant MQ as RabbitMQ
  participant P as Processor
  participant DB as MongoDB
  participant S as Subscriber
  MQ->>P: deliver (Attempt 1)
  P->>DB: upsert RECEIVED
  P->>S: POST /api/messages
  S-->>P: 503 or timeout (2s)
  P->>MQ: publish copy to messages.retry, x-attempts=1
  MQ-->>P: publisher confirm
  P->>MQ: ack original
  Note over MQ: copy waits 1s + jitter in retry queue, then dead-letters to messages
  MQ->>P: deliver copy (Attempt 2), then 2s and 4s waits for Attempts 3 and 4
  P->>S: POST /api/messages (Attempt 4)
  S-->>P: 503
  P->>DB: status=FAILED, attempts += 4
  P->>MQ: reject (requeue=false)
  MQ->>MQ: route via messages.dlx to messages.dlq
```

A `4xx` answer ends the Delivery after one Attempt: Failed and reject. See [ADR-0001](adr/0001-ack-after-delivery-retry-dlq.md) and [ADR-0005](adr/0005-delayed-queue-retry.md).

### 2.3 Redelivery

If the Processor dies after the Subscriber's 2xx but before the ack, RabbitMQ redelivers the message. The upsert by `_id` makes recording idempotent. The Subscriber logs a second CloudEvent with the same `id`, and duplicates are accepted. Delivery is **at-least-once**.

## 3. Messaging topology (RabbitMQ)

| Element | Name | Properties |
|---|---|---|
| Exchange | `messages` | direct, durable |
| Routing key | `message.submitted` | |
| Queue | `message-processor.messages` | durable, `x-dead-letter-exchange=messages.dlx`, `x-dead-letter-routing-key=message.submitted` |
| DLX | `messages.dlx` | direct, durable |
| DLQ | `messages.dlq` | durable, bound to `messages.dlx` with `message.submitted` |
| Retry exchange | `messages.retry` | direct, durable; carries retry copies (ADR-0005) |
| Retry queues | `message-processor.retry-1000`, `-2000`, `-4000` | durable, `x-dead-letter-exchange=messages`, `x-dead-letter-routing-key=message.submitted`, each bound to `messages.retry` under its own name. The name is the base delay in milliseconds; a copy's time-to-live is set on the copy and adds jitter |

- Producer (BFF): `smallrye-rabbitmq` outgoing channel, persistent delivery mode, publisher confirms. It waits for the confirm before answering, and answers 503 on nack or timeout.
- Consumer (Processor): `smallrye-rabbitmq` incoming channel, prefetch 10, manual ack via `Message.ack()`/`nack()`, and `failure-strategy=reject`. A rejected message goes to the DLX. The Processor also publishes retry copies to `messages.retry` on its own outgoing channel, with publisher confirms; the original is acknowledged only after the confirm.
- Topology is declared by the Processor (consumer side) through connector config, and the retry topology by `RetryTopology` at start-up; the BFF's channel declares only the `messages` exchange. Until the queue is bound, the broker confirms and discards what is published, so the queue must exist before the BFF accepts Submissions; in compose the BFF therefore starts after the Processor is healthy, and the Processor is ready only once its queue is being consumed. That orders startup only: a queue deleted later, or a deployment without this ordering, is not protected. In dev and test, Dev Services config pre-declares the whole topology, from one file shared by the services (`infra/quarkus-shared/`). Only the messaging adapter module and the configuration of each service know these names.

## 4. Data model (MongoDB)

Database `message_delivery`, collection `messages`, one document per Message:

```json
{
  "_id": "8f1c…uuid",
  "source": "+5511999998888",
  "destination": "+5521988887777",
  "originalText": "Olá",
  "translatedText": "Hello",
  "submittedAt": "2026-12-01T12:00:00Z",
  "status": "DELIVERED",
  "attempts": 1,
  "receivedAt": "2026-12-01T12:00:00.120Z",
  "deliveredAt": "2026-12-01T12:00:00.180Z"
}
```

The instants are stored as BSON dates; they are written as strings above only for reading. `translatedText` is omitted when absent. Index: `{status: 1, receivedAt: -1}` for troubleshooting queries. The document shape is known only to the Processor's persistence module.

## 5. Observability

See [ADR-0003](adr/0003-split-observability-otel-collector.md). For how to reach these UIs and read the data locally, see [local-inspection.md](local-inspection.md).

- **Quarkus services**: `quarkus-opentelemetry` + `quarkus-micrometer-opentelemetry`. Micrometer metrics, OTel traces and logs (`quarkus.otel.logs.enabled=true`) all go over OTLP to `otel-collector:4317`. Console logs are JSON in production mode.
- **Next.js**: `@vercel/otel` / OTel Node SDK. Exports traces over OTLP and injects `traceparent` into the BFF call.
- **Propagation**: W3C `traceparent` over HTTP, and as AMQP headers BFF → Processor (smallrye-rabbitmq tracing), so one trace spans every hop.
- **Log fields**: `messageId` in the MDC for every line handled for a Message, plus `traceId`/`spanId` from OTel. Phones are masked (`+55119****8888`) by a single masking utility per service.
- **Collector pipelines**: logs go to the `elasticsearch` exporter, metrics to the `prometheus` exporter (scraped by Prometheus) or remote-write, and traces to `otlp/tempo`.
- **Grafana**: datasources (Prometheus, Tempo) and one dashboard per service are provisioned from `infra/grafana/`. Panels cover HTTP server/client RED, JVM (heap, GC, threads), RabbitMQ consumer/producer, Mongo client and retry copies published.
- **Kibana**: a data view on the log index and a "Message pipeline" dashboard, kept in `infra/kibana/saved-objects.ndjson` and imported by a one-shot init container.

## 6. Runtime modes

| Mode | Command | Infra |
|---|---|---|
| Dev | `./gradlew :<service>:quarkusDev`, `npm run dev` in `frontend/` | Quarkus Dev Services: RabbitMQ, MongoDB, LGTM (Grafana) |
| Full (prod-like) | `docker compose --profile full up --build` | All services as JVM images + RabbitMQ (management), MongoDB, Elasticsearch, Kibana, Prometheus, Tempo, Grafana, OTel Collector |

In dev mode, the Processor reaches the Subscriber at a configurable URL. Run both services in dev, or point the URL at WireMock. In dev mode Kibana exists only if the compose observability profile is started separately.

## 7. Repository layout

```
/
├── settings.gradle                # includes bff, message-processor, subscriber-service
├── gradle/libs.versions.toml      # versions (Quarkus platform)
├── buildSrc/                      # convention plugin: Java 25 toolchain, Quarkus BOM
├── bff/
├── message-processor/
├── subscriber-service/
├── frontend/                      # Next.js
├── scripts/                       # smoke test, failure scenarios, DLQ redrive, roadmap helpers
├── infra/
│   ├── docker-compose.yml
│   ├── quarkus-shared/META-INF/   # Config shared by all services: logs, OTel, Dev Services topology
│   ├── otel-collector/config.yaml
│   ├── grafana/{provisioning,dashboards}/
│   ├── prometheus/prometheus.yml
│   ├── tempo/tempo.yaml
│   └── kibana/saved-objects.ndjson
├── docs/ (PRD, design, specs, roadmap, acceptance, adr/)
├── README.md                      # how to run and test the system
├── GLOSSARY.md
└── AGENTS.md (CLAUDE.md → AGENTS.md)
```

Package layout per Quarkus service: `br.com.lazarin.<service>` with `api` (REST resources, DTOs), `domain` (Message, PhoneNumber, rules), and `infra` (messaging, persistence, HTTP clients). Domain code never imports broker, DB or HTTP types.

## 8. Risks

| Risk | Mitigation |
|---|---|
| Java 25 support in the chosen Quarkus release | Roadmap item M0.1 verifies it with a real build before anything else. Fall back to Java 21 only via an explicit ADR. |
| A Message waiting to retry holds a prefetch slot | Not any more: it waits in a retry queue, not in the Processor (ADR-0005). The retry queues are durable, so a restart keeps the copies. |
| Elasticsearch memory on laptops | Single node, `ES_JAVA_OPTS=-Xms512m -Xmx512m`, security off locally (non-prod). |
| Duplicate CloudEvents on redelivery | Accepted by design; visible by `id` in Kibana. |
