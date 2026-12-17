# Product Requirements — Message Delivery

| | |
|---|---|
| Status | Accepted |
| Date | 2026-12-01 |
| Related | [design.md](design.md) · [specs.md](specs.md) · [roadmap.md](roadmap.md) · [GLOSSARY](../GLOSSARY.md) · [ADRs](adr/) |

## 1. Problem

We want a small but realistic event-driven system to study and demonstrate these topics:
- Quarkus microservices, asynchronous messaging and reliable Delivery
- CloudEvents
- full observability: logs, metrics and traces

A person submits a **Message** (Source, Destination, Original text, optional Translated text) through a web page. The system records it and delivers it to a **Subscriber**. Every step must be traceable in Kibana and measurable in Grafana. The whole system must run on a laptop with Docker and no external subscriptions.

## 2. Goals

- G1. Submit a Message from a web form and get immediate confirmation that the system has durably accepted it.
- G2. Never lose an accepted Message. Each one ends up **Delivered** or **Failed** (dead-lettered for inspection).
- G3. Follow any Message end to end by its Message ID across logs (Kibana) and traces (Grafana/Tempo).
- G4. Each microservice has a Grafana dashboard with its Quarkus/Micrometer metrics.
- G5. Same codebase runs in Quarkus dev mode (Dev Services) and as Docker containers in production mode.

## 3. Non-goals (v1)

- Translation. The system never translates; Translated text is supplied by the person.
- Real SMS sending or carrier integration.
- Authentication and authorization ([ADR-0006](adr/0006-authentication-out-of-scope.md)).
- Message status query API, DLQ redrive tooling.
- Production Kubernetes deployment. A local kind deployment is in scope (S18, L.6); native images are in scope as opt-in (L.4).
- Non-Brazilian or landline phone numbers.

## 4. Users

- **Submitter**: a person using the web page to submit Messages.
- **Operator / developer**: troubleshoots in Kibana and Grafana, and inspects the DLQ in the RabbitMQ management UI.

## 5. Functional requirements

| ID | Requirement |
|---|---|
| FR-1 | The front end provides a form to submit a Message with Source, Destination, Original text and optional Translated text, and shows the returned Message ID or the field errors. |
| FR-2 | Source and Destination must be Brazilian mobile numbers. Loose input is accepted (`(11) 99999-8888`, `11999998888`, `+55 11 99999-8888`) and normalized to E.164 (`+5511999998888`). The area code (DDD) must be a valid ANATEL DDD. Source may equal Destination. |
| FR-3 | Original text is required, trimmed, 1–1000 characters. Translated text is optional. If absent, null or blank it is treated as absent; if present it is trimmed, 1–1000 characters. Both texts may be equal. |
| FR-4 | The BFF exposes `POST /api/messages`, validates and normalizes the Message, and assigns a Message ID (UUID). It publishes the Message to RabbitMQ and answers `202 {messageId}` only after the broker confirms the publish. Invalid input gets `400` with field errors. Broker unavailable gets `503`. |
| FR-5 | The Message Processor consumes Messages and records each one in MongoDB (status Received) idempotently by Message ID. It then delivers the Message to the Subscriber Service over REST. |
| FR-6 | The Processor acknowledges the broker message only after the Subscriber answers 2xx, and then marks the Message Delivered. |
| FR-7 | On 5xx or timeout, the Processor retries Delivery (3 retries, exponential backoff with jitter). On 4xx or exhausted retries, it marks the Message Failed and dead-letters it to `messages.dlq`. |
| FR-8 | The Subscriber Service receives the Message over REST, wraps it in a CloudEvent (spec 1.0, structured JSON) and logs it. |
| FR-9 | The Subscriber Service supports configurable failure injection (`4xx`, `5xx`, `timeout`, with a rate), off by default, so retries and dead-lettering can be demonstrated. |
| FR-10 | All services log the steps needed for troubleshooting, each line carrying Message ID and trace ID. Phone numbers are masked in logs. |
| FR-11 | Logs from all services flow to Elasticsearch and are viewable in a provisioned Kibana dashboard. |
| FR-12 | Metrics from all microservices flow to Prometheus and are viewable in one provisioned Grafana dashboard per microservice. Traces flow to Tempo and are viewable in Grafana. |

## 6. Non-functional requirements

| ID | Requirement |
|---|---|
| NFR-1 | All microservices use Quarkus, Java 25 and Gradle (multi-project build). |
| NFR-2 | All microservices run locally with `quarkus dev` using Dev Services (RabbitMQ, MongoDB, LGTM). |
| NFR-3 | All components run as Docker containers via `docker compose` in production mode (JVM images). |
| NFR-4 | Front end uses **Next.js**. *Change from the original request, which said NestJS: NestJS is a server framework with no UI layer.* Next.js calls the BFF server side, so CORS is not needed. |
| NFR-5 | Persistence in MongoDB, messaging in RabbitMQ. |
| NFR-6 | Observability via OpenTelemetry (OTLP) through an OTel Collector. Kibana, Grafana and all backends run as local containers with no subscription. |
| NFR-7 | Delivery is at-least-once: no accepted Message is lost, and duplicates are tolerated. |
| NFR-8 | Phone numbers (PII) are masked in every log line and stored unmasked only in MongoDB. |
| NFR-9 | Code follows *A Philosophy of Software Design* principles (see [AGENTS.md](../AGENTS.md)). |

## 7. Acceptance criteria

- AC-1: Submitting a valid Message in the UI shows a Message ID. Within seconds, MongoDB holds it as Delivered and the Subscriber log has a CloudEvent with `id` = Message ID.
- AC-2: Submitting `(11) 99999-8888` stores `+5511999998888`. Submitting DDD `20` or a landline is rejected with a field error.
- AC-3: With `subscriber.fail-mode=5xx` and rate 1.0, the Message makes 4 Attempts, ends Failed, and appears in `messages.dlq`.
- AC-4: With `subscriber.fail-mode=4xx`, the Message makes exactly 1 Attempt and is dead-lettered.
- AC-5: With RabbitMQ stopped, the BFF answers `503`.
- AC-6: Searching a Message ID in Kibana shows log lines from the BFF, the Processor and the Subscriber. The trace in Grafana/Tempo spans front end → BFF → Processor → Subscriber.
- AC-7: Grafana shows one dashboard per microservice with HTTP, JVM and messaging/DB metrics populated.
- AC-8: `docker compose --profile full up` brings up the whole system from a clean checkout. `./gradlew :<service>:quarkusDev` works with no manual infra.
- AC-9: No raw phone number appears in any log line.
