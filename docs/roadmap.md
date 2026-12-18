# Roadmap — Message Delivery

Tracks every deliverable with its status and dependencies. One item = one PR. The rules for working an item are in [AGENTS.md](../AGENTS.md#per-item-workflow). Contracts live in [specs.md](specs.md).

**What can start now?** Run `./scripts/next-items.sh`. It also shows progress and the items being worked on.

**Status values**: `todo` · `blocked` (reason required in Notes) · `done`. An item is in progress while its pushed `item/<ID>-*` branch is not merged.
An item may start only when every item in **Depends on** is `done`. **Blocks** is the inverse of **Depends on**. Keep both columns in sync when editing.

Each milestone ends with the system runnable via `docker compose --profile full up`.

## Areas

Items that change the same area should not run in parallel. An item not listed here changes every area, so it runs alone. `./scripts/next-items.sh` reads this table.

| Area | Items |
|---|---|
| `bff/` | M1.1, M1.2, M1.3, M1.4 |
| `message-processor/` | M2.4, M2.5, M2.6, M2.7, L.1, L.2, L.3 |
| `subscriber-service/` | M2.1, M2.2, M2.3 |
| `frontend/` | M1.5, M3.3, M4.4, F.1 |
| `infra/` | M0.5, M3.2, M3.5, M3.6, M4.1, M4.2, M4.3, L.6 |

## Dependency graph

```mermaid
graph LR
  M0_1[M0.1] --> M0_2[M0.2]
  M0_2[M0.2] --> M0_5[M0.5]
  M0_3[M0.3] --> M0_5[M0.5]
  M0_4[M0.4] --> M0_5[M0.5]
  M0_2[M0.2] --> M1_1[M1.1]
  M1_1[M1.1] --> M1_2[M1.2]
  M1_2[M1.2] --> M1_3[M1.3]
  M1_2[M1.2] --> M1_4[M1.4]
  M0_4[M0.4] --> M1_5[M1.5]
  M1_2[M1.2] --> M1_5[M1.5]
  M0_2[M0.2] --> M2_1[M2.1]
  M2_1[M2.1] --> M2_2[M2.2]
  M2_1[M2.1] --> M2_3[M2.3]
  M0_2[M0.2] --> M2_4[M2.4]
  M1_3[M1.3] --> M2_4[M2.4]
  M2_4[M2.4] --> M2_5[M2.5]
  M2_5[M2.5] --> M2_6[M2.6]
  M2_1[M2.1] --> M2_6[M2.6]
  M2_4[M2.4] --> M2_7[M2.7]
  M0_5[M0.5] --> M2_8[M2.8]
  M1_3[M1.3] --> M2_8[M2.8]
  M1_5[M1.5] --> M2_8[M2.8]
  M2_2[M2.2] --> M2_8[M2.8]
  M2_6[M2.6] --> M2_8[M2.8]
  M0_2[M0.2] --> M3_1[M3.1]
  M0_3[M0.3] --> M3_2[M3.2]
  M3_1[M3.1] --> M3_2[M3.2]
  M1_5[M1.5] --> M3_3[M3.3]
  M3_2[M3.2] --> M3_3[M3.3]
  M2_8[M2.8] --> M3_4[M3.4]
  M3_3[M3.3] --> M3_4[M3.4]
  M2_8[M2.8] --> M3_5[M3.5]
  M3_2[M3.2] --> M3_5[M3.5]
  M2_8[M2.8] --> M3_6[M3.6]
  M3_2[M3.2] --> M3_6[M3.6]
  M2_8[M2.8] --> M4_1[M4.1]
  M4_1[M4.1] --> M4_2[M4.2]
  M2_3[M2.3] --> M4_2[M4.2]
  M1_4[M1.4] --> M4_3[M4.3]
  M2_2[M2.2] --> M4_3[M4.3]
  M2_7[M2.7] --> M4_3[M4.3]
  M2_8[M2.8] --> M4_4[M4.4]
  M3_4[M3.4] --> M4_5[M4.5]
  M3_5[M3.5] --> M4_5[M4.5]
  M3_6[M3.6] --> M4_5[M4.5]
  M4_1[M4.1] --> M4_5[M4.5]
  M4_2[M4.2] --> M4_5[M4.5]
  M4_3[M4.3] --> M4_5[M4.5]
  M4_4[M4.4] --> M4_5[M4.5]
```

## M0 — Skeleton — repo, build, infra baseline

| ID | Item | Status | Depends on | Blocks | Spec | Notes |
|---|---|---|---|---|---|---|
| M0.1 | Gradle multi-project root, Java 25 toolchain, Quarkus BOM; prove Java 25 builds | done | — | M0.2 | [S14](specs.md#s14-build-and-runtime) | Quarkus 3.40.2; JDK 25 auto-provisioned by the Gradle toolchain; minimal `bff` module proves boot. |
| M0.2 | Scaffold message-processor and subscriber-service; api/domain/infra layout, health and Dockerfile.jvm for all three (bff skeleton exists since M0.1) | done | M0.1 | M0.5, M1.1, M2.1, M2.4, M3.1 | [S14](specs.md#s14-build-and-runtime) | Shared `infra/docker/Dockerfile.jvm` recipe, one image per service; health + image packaging in the convention plugin. |
| M0.3 | Compose `infra` profile: RabbitMQ (management) + MongoDB with health checks | done | — | M0.5, M3.2 | [S14](specs.md#s14-build-and-runtime) | RabbitMQ 4.4.1 + MongoDB 8.3.17, localhost-only ports, overrides in `infra/.env`. |
| M0.4 | Scaffold Next.js app + Dockerfile | done | — | M0.5, M1.5 | [S13](specs.md#s13-front-end-nextjs) | Next.js 16.5.0, standalone output, Alpine image (non-root, HEALTHCHECK). |
| M0.5 | Compose `full` profile running all four app containers | done | M0.2, M0.3, M0.4 | M2.8 | [S14](specs.md#s14-build-and-runtime) | Read the app image tag from a variable, so parallel worktrees do not run each other's images. `APP_IMAGE_TAG` (default `0.1.0-SNAPSHOT`); compose uses prebuilt images, it does not build. Service wiring (RabbitMQ/Mongo env) comes with the items that add the extensions. |

## M1 — Submission — BFF and front end

| ID | Item | Status | Depends on | Blocks | Spec | Notes |
|---|---|---|---|---|---|---|
| M1.1 | BFF domain: Message, PhoneNumber (BR normalization + DDD list), text rules | done | M0.2 | M1.2 | [S1](specs.md#s1-message-model), [S2](specs.md#s2-phone-numbers), [S3](specs.md#s3-text-rules) | |
| M1.2 | BFF `POST /api/messages` with 400 field errors and single exception mapper | done | M1.1 | M1.3, M1.4, M1.5 | [S4](specs.md#s4-bff-api) | Until M1.3, `202` is answered without publishing (the Message is dropped); `503` arrives with M1.3. |
| M1.3 | BFF publish with confirms (202 after confirm, 503 on failure), Dev Services topology | done | M1.2 | M2.4, M2.8 | [S4](specs.md#s4-bff-api), [S5](specs.md#s5-broker-message-amqp) | Publishing is `MessagePublisher` (SmallRye `MutinyEmitter`, publisher confirms). Compose passes the broker connection to services through the `x-rabbitmq-client` anchor. |
| M1.4 | BFF logging: phone masking + messageId MDC | done | M1.2 | M4.3 | [S11](specs.md#s11-logging-and-pii) | The BFF's masking function is `PhoneNumber.mask`; the `messageId` MDC is set in `MessageResource`. |
| M1.5 | Next.js form + Server Action + error/503/success UX | done | M0.4, M1.2 | M2.8, M3.3 | [S13](specs.md#s13-front-end-nextjs) | Front end unit tests run with `npm test` (`node --test`, no test library). |

## M2 — Delivery — Processor and Subscriber

| ID | Item | Status | Depends on | Blocks | Spec | Notes |
|---|---|---|---|---|---|---|
| M2.1 | Subscriber `POST /api/messages` (202/400) | done | M0.2 | M2.2, M2.3, M2.6 | [S8](specs.md#s8-subscriber-endpoint) | Logs a plain "Delivery received" line with `messageId` in the MDC; the CloudEvent log is M2.2, failure injection M2.3. |
| M2.2 | Subscriber CloudEventLogger (structured, masked) | done | M2.1 | M2.8, M4.3 | [S9](specs.md#s9-cloudevent-built-in-subscriber-only), [S11](specs.md#s11-logging-and-pii) | JSON console logs in `prod` for the Subscriber; OTel log export comes with M3.1. CloudEvents SDK 3.0.0, the `cloudevents-api` version the Quarkus BOM pins. |
| M2.3 | Subscriber failure injection (`fail-mode`, `fail-rate`) | done | M2.1 | M4.2 | [S10](specs.md#s10-failure-injection-subscriber) | `DeliveryReceipt` owns the `messageId` MDC for the whole request; code handling a Delivery must not set or remove it. |
| M2.4 | Processor consumer, queue + DLX/DLQ topology, malformed → reject | done | M0.2, M1.3 | M2.5, M2.7 | [S5](specs.md#s5-broker-message-amqp), [S6](specs.md#s6-message-processor) | Topology is declared by the Processor's `messages-in` channel; Dev Services pre-declare the same from `infra/quarkus-shared/`. A usable Message is recorded, delivered and acknowledged since M2.6. |
| M2.5 | Processor Mongo upsert, status model, index | done | M2.4 | M2.6, L.1 | [S6](specs.md#s6-message-processor), [S7](specs.md#s7-mongodb-document) | Recording is `MessageStore` (plain MongoDB client, upsert with `$setOnInsert`). A Message that cannot be recorded is dead-lettered (S6). |
| M2.6 | Processor Delivery: SubscriberClient, retry/abort, ack/reject, status updates | done | M2.5, M2.1 | M2.8, L.2, L.3 | [S6](specs.md#s6-message-processor) | Delivery is non-blocking: the retry was `SubscriberTransport.send`'s `@Retry` (Fault Tolerance, scheduled backoff), so a Message in backoff held no worker; `BackoffTest` checked this with one worker thread. Retries are no longer in-process: superseded by L.3 (ADR-0005). The ack moved after the status is stored (ADR-0001). Status writes are `MessageStore.markDelivered`/`markFailed`, failures as `RecordingFailedException`. Attempts are counted in memory and written with the final status, not per Attempt (S6): a crash mid-retry loses the count, and design §2.2 says the same. `MessageIdScope` puts `messageId` in the MDC for the continuations on other threads; the consumer's own MDC handling is still the synchronous part only, for M2.7 to own. The Subscriber URL is set in compose (`QUARKUS_REST_CLIENT_SUBSCRIBER_URL`); the timeout is in milliseconds (the REST client reads plain longs). |
| M2.7 | Processor logging: masking + messageId MDC + Attempt outcomes | done | M2.4 | M4.3 | [S11](specs.md#s11-logging-and-pii) | One owner of the `messageId` MDC key: `MessageIdScope`, opened by each step that logs (receipt, Attempt, outcome, ack/nack); `MessageConsumer` no longer sets the key. `PhoneMask` (domain) is the Processor's masking function; the received line shows masked source and destination (S11 updated). Each accepted Attempt logs INFO, each retried Attempt WARN, an abandoned Delivery one ERROR. Follow-ups: `CapturedLog` is still copied in all three services, so the shared test-fixtures module is not done; no test asserts the connector's own line for an ack or nack after Delivery. |
| M2.8 | Pipeline runs end to end in compose `full` (milestone gate) | done | M0.5, M1.3, M1.5, M2.2, M2.6 | M3.4, M3.5, M3.6, M4.1, M4.4 | [S14](specs.md#s14-build-and-runtime) | Check that on a fresh broker volume no Submission can be accepted before the queue exists (see M2.4). The BFF connects to the broker on the first Submission, and until then reports ready even with a wrong host or credentials: the gate must submit a Message, not rely on health checks. Since M2.4 compose starts the BFF after `message-processor` is healthy, and the Processor's `QueueReadiness` keeps it unready until the queue has a consumer. Only startup order is protected. M2.6 added `QUARKUS_REST_CLIENT_SUBSCRIBER_URL` to the Processor in compose: the gate must show a Delivery reaching `subscriber-service`, and a stored DELIVERED status. Gate passed on a fresh `full` stack (project `message-delivery-m2-8`, tag `m2-8`): queue `message-processor.messages` had 1 consumer before the first Submission; POST gave 202; Processor delivered on Attempt 1 (HTTP 202); Mongo showed `DELIVERED`, `attempts: 1`; Subscriber logged the CloudEvent with that `id`. Startup order still is the only guard (see above). |

## M3 — Observability

| ID | Item | Status | Depends on | Blocks | Spec | Notes |
|---|---|---|---|---|---|---|
| M3.1 | OTel + Micrometer-OTel extensions and OTLP config in all services (LGTM in dev) | done | M0.2 | M3.2 | [S12](specs.md#s12-observability) | Extensions and `quarkus-logging-json` are in the convention plugin; LGTM Dev Services are `quarkusDev` and test only. Shared settings (log format and JSON `%dev,test` override, test port, `quarkus.otel.logs.enabled`, prod OTLP endpoint, the Dev Services topology) are one classpath file, `infra/quarkus-shared/META-INF/microprofile-config.properties`, at ordinal 100; each service keeps its name in `quarkus.application.name`. `SharedConfigTest` (bff) asserts the test-profile keys reach the service; no test asserts the OTel wiring: the build and a prod-jar start of subscriber-service (JSON logs, OTLP export attempted) were the checks. Follow-ups: (1) the topology reaches every service, but only bff and message-processor use the broker. Subscriber dev and test start log WARN "Unrecognized configuration key quarkus.rabbitmq.devservices…" for it. Fix by splitting the topology into a file only those two services load, which needs a build-time merge with the shared file (both are META-INF/microprofile-config.properties and Gradle rejects duplicates), or a messaging module both depend on. (2) Resolved by M3.2: `full` no longer logs "Failed to export … otel-collector". (3) Metrics and traces leave the services but nothing receives them before M3.2. (4) The prod endpoint resolves only inside compose: a prod jar run outside it logs an exporter WARN per batch; the Delivery path is unaffected. |
| M3.2 | Compose observability: OTel Collector, Elasticsearch, Kibana, Prometheus, Tempo, Grafana | done | M0.3, M3.1 | M3.3, M3.5, M3.6 | [S12](specs.md#s12-observability) | Services in `infra` and `full`; configs in `infra/otel-collector`, `infra/prometheus`, `infra/tempo`, `infra/grafana/provisioning`. Logs land in `logs-generic-default` (ECS mapping, top-level `messageId`) for M3.6. Follow-ups: (1) the Collector has no health check (image has no shell or curl); Prometheus's scrape of it is the signal. (2) Grafana has only the Prometheus and Tempo datasources; dashboards folder `infra/grafana/dashboards` was empty (`.gitkeep`) until M3.5 filled it. (3) Grafana admin password defaults to `admin` (`GRAFANA_ADMIN_PASSWORD` in `infra/.env`); local only. (4) `infra/.env` needs `APP_IMAGE_TAG` set to the tag built, or compose runs the default `0.1.0-SNAPSHOT` images. (5) Tempo's HTTP port is not published; reach traces through Grafana. |
| M3.3 | Next.js OTel instrumentation + traceparent to BFF | done | M1.5, M3.2 | M3.4 | [S12](specs.md#s12-observability), [S13](specs.md#s13-front-end-nextjs) | SDK in `frontend/src/tracing.ts` (NodeSDK, OTLP gRPC, started by `instrumentation.ts`); `traceparent` written in `bff.ts`. Failure lines show the trace ID, not a Message ID: a failed Submission has no Message ID (S4 503 may still be published later). Verified: Playwright happy path against the standalone build with the Collector (debug exporter), and the BFF received the `traceparent` of the exported `fetch POST` span's trace. Not verified: the compose `full` stack. Follow-ups: (1) `next.config.ts` lists `@grpc/grpc-js` as a server external package; without it Next's bundled gRPC breaks the exporter ("Channel credentials must be a ChannelCredentials object"). (2) Front end `console` logs do not reach Kibana; only traces leave the front end. (3) BatchSpanProcessor may drop the last spans on SIGTERM; not checked. |
| M3.4 | Single trace FE → BFF → AMQP → Processor → Subscriber verified | done | M2.8, M3.3 | M4.5 | [S12](specs.md#s12-observability) | Verified on compose `full` (project `message-delivery-m3-4`, tag `m3-4`, ports shifted): one Playwright happy path through the front end; Tempo trace `337996e9850409cb3185aeb05e1065d` holds 10 spans from all four services under one trace ID: `frontend` `POST /` → `fetch POST` → `bff` `POST /api/messages` → `messages publish` (PRODUCER) → `message-processor` `message-processor.messages receive` (CONSUMER, child of the publish span) → `message-processor` `POST /api/messages` (client) → `subscriber-service` `POST /api/messages`. No code change: Quarkus propagates the context over the RabbitMQ channels. Follow-ups: (1) Only the first delivery was traced. The retry copies go through the `messages-retry` channel and a retry queue; check in M4.2 that their Attempts stay in the same trace. (2) The check used one Submission; it is not a regression test. Add one to the M4.2 or M4.5 scenarios if CI needs it. |
| M3.5 | Grafana dashboards per service, provisioned | done | M2.8, M3.2 | M4.5 | [S12](specs.md#s12-observability) | Dashboards `infra/grafana/dashboards/{bff,message-processor,subscriber-service}.json`, loaded by the existing provisioning (`disableDeletion`, no UI edits). Panels query the metric names the services export through the Collector in this build (Quarkus 3.40); the names are in the dashboard files. Channel metrics come from `smallrye.messaging.observation.enabled=true` in the shared config, driver metrics from `quarkus.mongodb.metrics.enabled=true` in the processor. Every query was checked against Prometheus on a running `full` stack; the Subscriber's non-2xx panel was checked with `SUBSCRIBER_FAIL_MODE=5xx`. Follow-ups: (1) A panel is only as good as its metric names: a Quarkus upgrade that renames them empties the panels silently; recheck the dashboards then. (2) No metric counts final Delivery outcomes (DELIVERED vs abandoned); the Attempts panel shows HTTP outcomes per Attempt, so a Delivery abandoned after retries is not one series. Add a counter in the Processor if M4.5 needs it. (3) Subscriber timeouts (`subscriber.fail-mode=timeout`) show as latency, not as non-2xx. (4) Found while testing, not fixed: after the Collector container was recreated, the running Processor logged `Failed to export` on every batch, and restarting the services stopped it (observed once); the M4.2 failure scenarios should restart the services after a Collector restart. (5) The Collector's Prometheus exporter drops series that stop updating for a while, so an idle system shows gaps. |
| M3.6 | Kibana data view + Message pipeline dashboard via init container | done | M2.8, M3.2 | M4.5 | [S12](specs.md#s12-observability) | Saved objects in `infra/kibana/saved-objects.ndjson` (data view on `logs-generic-default`, saved search "Message log stream", "Errors per service", "Delivery outcomes", dashboard "Message pipeline"), imported by one-shot `kibana-init` (same Kibana image, `overwrite=true`, profiles `infra` and `full`). Verified on a running stack: import OK, a second `up` re-imports cleanly, dashboard renders with a Message's log lines, error count and outcome counts. Follow-ups: (1) The log stream filters by `messageId:*`; narrow to one Message with the dashboard query bar (`messageId: "<id>"`), not a control. (2) `message` is `match_only_text`, so "Delivery outcomes" counts lines by phrase (Delivered / Retry scheduled / Failed, dead-lettered). Retry lines count Attempts, and a phrase change in the Processor logs silently empties that panel. (3) Edits made in the Kibana UI are overwritten by the next `up`; change the ndjson instead. (4) Frontend not started in this check (its image was not built); the Kibana path does not depend on it. |

## M4 — Verification and hardening

| ID | Item | Status | Depends on | Blocks | Spec | Notes |
|---|---|---|---|---|---|---|
| M4.1 | Compose end-to-end smoke test (AC-1, AC-2) | done | M2.8 | M4.2, M4.5 | [S15](specs.md#s15-testing) | `scripts/smoke-test.sh` (run it on the stack up): POST to the BFF, poll Mongo for DELIVERED, check the stored phones are normalized (AC-2), check the Subscriber log for the CloudEvent with that `id` (AC-1). Passed on compose `full` (project `message-delivery-m4-1`, tag `m4-1`); an unreachable BFF exits `1`. Not covered: a Delivery that fails or never ends (only the timeout, AC-3/AC-4 are M4.2); the UI half of AC-1 is M4.4. Each run leaves a Message in Mongo and in the Subscriber log. Trap in the shell: `scripts/redrive-dlq.sh` sources `infra/.env` after the exported `RABBITMQ_*` values, which replaces them; the smoke test reads only `BFF_PORT` from that file, so shell exports reach compose unchanged. The redrive script is not fixed. From now on the smoke test is part of every item's definition of done. |
| M4.2 | Failure scenario tests: retries, 4xx, broker down (AC-3, AC-4, AC-5) | done | M4.1, M2.3 | M4.5 | [S15](specs.md#s15-testing) | `scripts/failure-scenarios.sh` (run on compose `full`, S15): AC-3 (Subscriber 503: 4 Attempts, FAILED, one copy in `messages.dlq`), AC-4 (400: 1 Attempt, FAILED, DLQ), AC-5 (RabbitMQ stopped: 503 `broker_unavailable`, 202 and DELIVERED after restart). Compose passes `SUBSCRIBER_FAIL_MODE`, `SUBSCRIBER_FAIL_RATE`, `SUBSCRIBER_FAIL_DELAY` to `subscriber-service` (defaults `none`, `1.0`, `5s`). Two BFF connector traps (SmallRye RabbitMQ 4.37.0, Vert.x 4.5.36), read in source: (1) pending confirms leak the 1024 `max-inflight-messages`; (2) a failed first publish is cached until restart. Both are covered as regression scenarios (`broker-flood`: 1100 outage Submissions, then 202 and DELIVERED; `bff-restart-outage`: BFF restarted while RabbitMQ is down, then 202 and DELIVERED). Neither trap reproduced on this build: every check recovered without a restart. The scenarios would catch a regression; they do not prove the leak is absent. Follow-up: a 503 takes about 5 s (confirm timeout), so `broker-flood` takes about a minute. Passed on compose `full` (project `message-delivery-m4-2`, tag `m4-2`). |
| M4.3 | PII leak test — no raw phone in logs (AC-9) | done | M1.4, M2.2, M2.7 | M4.5 | [S11](specs.md#s11-logging-and-pii), [S15](specs.md#s15-testing) | `infra/PiiLeakTest` (BFF, DEBUG on every logger except the test's HTTP client) sends each log path: accepted, confirmed, both field rejections, blank and over-long text, unreadable body, broker nack. Every number form (typed, `+55`, `55`, national, with or without separators) and text must be absent from all captured lines. `org.apache.http` (the test's own HTTP client, which logs request bodies at DEBUG) is held at INFO on purpose. Mutation check: logging `message.source()` raw fails it. Follow-ups: (1) The `Submission body not read` WARN in `UnreadableBodyInterceptor` is not reached by any test: no HTTP input reaches a non-Jackson read failure here. (2) The publish timeout path (`Publish failed`, timeout) is checked in `UnreachableBrokerTest`, with its own profile. |
| M4.4 | Playwright happy path | done | M2.8 | M4.5 | [S15](specs.md#s15-testing) | The happy path needs the compose stack and no front-end change; the Message ID is in the `status` role region after submit. `npm run test:e2e` (in `frontend/`) runs against `PLAYWRIGHT_BASE_URL` (default `http://localhost:3000`) and starts nothing; run it with the stack up. Chromium only; `@playwright/test` pinned to 1.65.1 (released 2026-11-13). Passed on compose `full` (project `message-delivery-m4-4`, tag `m4-4`, `FRONTEND_PORT=3002`). Follow-up for M4.1: the test checks the Message ID only, not delivery; M4.1 covers DELIVERED. |
| M4.5 | Hardening: README, AC checklist (AC-6, AC-7, AC-8), docs refresh | done | M3.4, M3.5, M3.6, M4.1, M4.2, M4.3, M4.4 | L.4, L.5, L.6 | all | `README.md` (run, test, ports, operating notes) and `docs/acceptance.md` (AC-1…AC-9 with how each is checked and the last pass). AC-6: a Message ID in Elasticsearch/Kibana logs shows lines from the BFF, the Processor and the Subscriber; a front-end Submission gives one Tempo trace of 11 spans across four services. AC-7: all 38 dashboard panel queries return series. AC-8: `compose --profile full up --wait` passed after `down -v`; `quarkusDev` for bff, message-processor and subscriber-service reached `/q/health/ready` UP. Passed on compose `full` (project `message-delivery-m4-5`, tag `m4-5`). Follow-ups: (1) Once, `up --wait` on fresh volumes exited 1 after `kibana-init-1 exited (0)` with no error line; it passed on the next runs. Cause not found: reproduce by `down -v` and repeating `up --wait`, and check whether `--wait` treats the one-shot `kibana-init` exit as failure. (2) M3.4 follow-up 1 is closed: a Message that needs 3 retries stays in one trace (4 Processor `receive` spans, 3 `messages.retry` publishes). (3) M3.5 follow-up 2 still open: no counter for final Delivery outcomes. (4) The Subscriber dashboard's `Non-2xx responses` panel is empty on a healthy system; it fills only with failures. (5) First `quarkusDev` start of a service takes 11 to 108 s when the Dev Services images are not cached (image pull watchdogs). (6) Design docs refreshed: `design.md` repository layout, `specs.md` S15 points to the acceptance checklist. |

## Later

| ID | Item | Status | Depends on | Blocks | Spec | Notes |
|---|---|---|---|---|---|---|
| F.1 | Phone mask in the Submission form | done | M1.5 | — | [S13](specs.md#s13-front-end-nextjs) | Recorded after the fact: built on branch `fe-phone-mask`, not from a planned item. Source and Destination show digits as `(DD) 9XXXX-XXXX` while typing (`frontend/src/submission/phone-mask.ts`). Checked: unit tests (`phone-mask.test.ts`), lint, `tsc`, production build, headless Chromium. Follow-ups: (1) backspacing over a separator re-inserts it, so deleting one digit may take two presses; (2) a typed `+55` shows as `(55) …` until the number passes 11 digits; (3) landlines are shown in the mobile shape, which the form accepts only for mobiles; (4) not run on compose: rebuild the front end image (`docker build -t message-delivery/frontend:0.1.0-SNAPSHOT frontend`) and recreate the `frontend` container. |
| L.1 | Message status query endpoint | done | M2.5 | — | [S16](specs.md#s16-message-status-query-processor) | Served by the Processor (`GET /api/messages/{messageId}`, port 8081), which owns MongoDB; the Processor has no published port in compose, so only services on the compose network reach it. Follow-ups: the BFF does not proxy it yet, and the front end does not show it (M4.4 reads the Message ID only). The 503 path is tested through the exception mapper, not with MongoDB actually down. |
| L.2 | DLQ redrive tool | done | M2.6 | — | [S17](specs.md#s17-dlq-redrive-operator-script) | `scripts/redrive-dlq.sh` moves messages from `messages.dlq` back to the Processor's queue through the management API: publish, then remove from the DLQ (at-least-once). Chosen over the RabbitMQ shovel plugin, which needs a broker change to enable. Checked by hand against compose only, not in CI. Follow-up: the MongoDB outage problem is unchanged. Every Message consumed during an outage longer than the S6 waits is dead-lettered unrecorded, and needs a redrive. Pausing consumption instead needs a spec change, not done here. |
| L.3 | Delayed-queue retry (supersede in-process backoff, new ADR) | done | M2.6 | — | [S6](specs.md#s6-message-processor) | Retries wait in delayed retry queues, not in the Processor (ADR-0005, which supersedes ADR-0001's retry part). `RetrySchedule` owns the backoff, `RetryTopology` declares the queues at start-up, `RetryQueues` republishes copies with an `x-attempts` header, and `SubscriberClient` makes one Attempt. `@Retry` and `quarkus-smallrye-fault-tolerance` are gone. Follow-ups: the redrive script drops `x-attempts`, so a redriven Message starts a new Delivery (S17); queues are named by base delay, so a backoff change leaves the old queues behind for manual deletion; the Processor no longer starts without the broker, as it already needed MongoDB for its indexes. Checked by the Dev Services tests only; not yet checked by hand against compose, and the redrive script change is not tested. |
| L.4 | Native images | done | M4.5 | — | — | Opt-in native executables; JVM stays the default. Build flags and Docker memory in README. Follow-ups: (1) `smoke-test.sh` failed the CloudEvent check in 1 run of 5 on the native stack: its `--since` window compared host time with Docker's VM-clock log stamps. The window is removed; 8 of 8 passed after. (2) Not checked natively: failure scenarios (M4.2), the retry path, Dev Services tests (JVM only). (3) Native-only: Jackson sees no members of a type it serializes unless it is `@RegisterForReflection`ed (the BFF broker `Body` is). Any new outgoing wire type needs the same, and the JVM tests will not catch a miss. (4) After a base-image change, `docker build` the native Dockerfile with `--no-cache`; the Gradle image task does not re-run it. Unverified lead: it may not declare the Dockerfile as an input. |
| L.6 | Kubernetes deployment | done | M4.5 | — | [S18](specs.md#s18-kubernetes-deployment-local) | Local only: kustomize manifests in `infra/k8s/` for the whole system on a kind cluster, no Ingress, no observability. Checked by hand on kind: all pods ready, one Submission reaches DELIVERED. Follow-ups: (1) Images are loaded into kind by hand; no registry. (2) Not checked on a cluster other than kind. (3) RabbitMQ and MongoDB are single replicas with no backup. (4) The busybox init containers depend on `nc` and `wget`, so the image tag is pinned to `1.37`. (5) `scripts/k8s-deploy.sh` and `scripts/k8s-smoke-test.sh` were added after the row was first written: one change, redeploy and test. Gotcha: Gradle's build cache can skip the image step, so the script uses `clean` and `--no-build-cache`. (6) A rollout once left an old subscriber pod `Terminating` for about 18 min; cause not found. |
