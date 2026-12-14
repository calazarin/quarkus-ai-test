# Acceptance checklist

Evidence for the acceptance criteria in [PRD.md](PRD.md#7-acceptance-criteria) (AC-1…AC-9). Each row names how the criterion is checked and the last run that passed. Re-run the checks after a change that touches the criterion (see [AGENTS.md](../AGENTS.md#definition-of-done)).

Last full run: 2026-12-13, compose `full` (project `message-delivery-m4-5`, image tag `m4-5`, ports shifted in `infra/.env`), branch `item/M4.5-hardening`.

| AC | Criterion | How it is checked | Result |
|---|---|---|---|
| AC-1 | A valid Message shows a Message ID in the UI; within seconds MongoDB holds it as Delivered and the Subscriber log has a CloudEvent with that `id` | `scripts/smoke-test.sh` (Mongo and Subscriber log); `frontend` Playwright test shows the Message ID | Pass: smoke test and Playwright passed on the same stack |
| AC-2 | `(11) 99999-8888` is stored as `+5511999998888`; DDD `20` and landlines are rejected with a field error | Smoke test checks the stored phones; BFF unit and `@QuarkusTest` tests cover the rejections (M1.1, M1.2) | Pass |
| AC-3 | `subscriber.fail-mode=5xx`, rate 1.0: 4 Attempts, Failed, one copy in `messages.dlq` | `scripts/failure-scenarios.sh retries-5xx` | Pass |
| AC-4 | `subscriber.fail-mode=4xx`: exactly 1 Attempt, dead-lettered | `scripts/failure-scenarios.sh no-retry-4xx` | Pass |
| AC-5 | RabbitMQ stopped: the BFF answers `503` | `scripts/failure-scenarios.sh broker-down`, plus `broker-flood` and `bff-restart-outage` for recovery | Pass |
| AC-6 | Kibana search of a Message ID shows log lines from the BFF, the Processor and the Subscriber; a Grafana/Tempo trace spans front end → BFF → Processor → Subscriber | See [AC-6 evidence](#ac-6-evidence) below | Pass |
| AC-7 | One Grafana dashboard per microservice, HTTP, JVM and messaging/DB metrics populated | Provisioned dashboards `BFF`, `Message Processor`, `Subscriber Service` in Grafana; every panel query run against Prometheus | Pass: 38 of 38 panel queries return series |
| AC-8 | `docker compose --profile full up` starts the whole system; `./gradlew :<service>:quarkusDev` works with no manual infra | See [AC-8 evidence](#ac-8-evidence) below | Pass, with one flaky `--wait` run (see below) |
| AC-9 | No raw phone number in any log line | `infra/PiiLeakTest` (M4.3) covers every log path of the BFF; the compose logs searched for raw phone digits | Pass |

## AC-6 evidence

- **Kibana / logs.** Searching the Message ID `c8dd6e2f-34af-4ecf-81f8-a4d247c3804a` in the `logs-generic-default` index (the data view behind the "Message log stream" saved search) returns 9 lines (checked on the stack before its volumes were recreated): 3 from `bff`, 4 from `message-processor`, and the Subscriber's CloudEvent and "Delivery received" lines from `subscriber-service`. The Message ID is also the CloudEvent `id`. Kibana's saved objects (data view, searches, "Message pipeline" dashboard) are imported by `kibana-init`.
- **Grafana / Tempo.** A Submission made through the front end (Playwright run, trace `e28f6abe64f0108a1d072336011b6cf1`) holds 11 spans from four services: `frontend` `POST /` and `fetch POST`, `bff` `POST /api/messages` and `messages publish`, `message-processor` `messages receive` (consumer) and `POST /api/messages` (client), and `subscriber-service` `POST /api/messages`. The log lines for the same trace ID come from `bff`, `message-processor` and `subscriber-service`.
- **Retries stay in the trace.** A Message with the Subscriber in `5xx` mode (trace `18a95093bb7880c4d3c7cd7add2d25c0`) holds 4 Processor `receive` spans, 4 Subscriber calls and 3 `messages.retry` publishes under one trace ID. This closes the M3.4 follow-up on retry traces.

## AC-8 evidence

- `docker compose -f infra/docker-compose.yml --profile full up -d --wait` after `down -v` (fresh volumes) exited 0, with all health checks passing. Images: `message-delivery/{bff,message-processor,subscriber-service,frontend}:m4-5`, built with `./gradlew build -Dquarkus.container-image.build=true -Dquarkus.container-image.tag=m4-5` and `docker build`.
- `./gradlew :bff:quarkusDev`, `:message-processor:quarkusDev` and `:subscriber-service:quarkusDev` each started with no infrastructure running; Dev Services started RabbitMQ, MongoDB and LGTM, and `/q/health/ready` reported `UP` for each. The first start of each service took 11 to 108 s, mostly image pulls.
- **Flaky start:** on the first `up --wait` after creating the volumes, Compose exited 1 after reporting `kibana-init-1 exited (0)`, with no error line. The next `up --wait` and one more run after `down -v` exited 0. The cause is not known; it is recorded as a follow-up in the roadmap.

## Known gaps in the evidence

- The `Non-2xx responses` panel in the Subscriber dashboard is empty when nothing fails. It fills during the failure scenarios; it was empty in the first run and had series after the `5xx` check.
- No metric counts final Delivery outcomes (Delivered vs abandoned). The Attempts panel shows HTTP outcomes per Attempt (roadmap M3.5 follow-up 2).
- The checks above run by hand against the compose stack. Nothing runs them automatically: the repository has no CI, and only `./gradlew build` and `npm test` run without a person.
