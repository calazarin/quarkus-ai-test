# Message Delivery

A study system for one flow: a submitter sends a Message from a web form, and the Message reaches a Subscriber, with every step logged, traced and measured.

```
Next.js front end ──POST──▶ BFF (Quarkus) ──AMQP, confirmed──▶ RabbitMQ
                                                                  │
                         MongoDB ◀──record── Message Processor ◀──┘
                                                  │
                                                  └──POST──▶ Subscriber Service
                                                              (logs a CloudEvent)
```

- **Front end** (`frontend/`, Next.js 16): the form and a Server Action that calls the BFF.
- **BFF** (`bff/`, Quarkus): validates and normalizes a Submission, assigns the Message ID, publishes to RabbitMQ and waits for the broker's confirm. Answers `202` with the Message ID, or `400` with field errors, or `503`.
- **Message Processor** (`message-processor/`, Quarkus): consumes from RabbitMQ, records the Message in MongoDB, delivers it to the Subscriber, retries with delayed queues, and dead-letters what it cannot deliver.
- **Subscriber Service** (`subscriber-service/`, Quarkus): receives a Delivery, logs it as a CloudEvent, and can inject failures for testing.
- **Observability** (`infra/`): logs go to Kibana, metrics and traces to Grafana (Prometheus, Tempo).

To look inside a running stack (ports, Kibana, Grafana, Subscriber logs, MongoDB queries), see [docs/local-inspection.md](docs/local-inspection.md). The design is in [docs/design.md](docs/design.md). The exact contracts are in [docs/specs.md](docs/specs.md). The product requirements and the acceptance criteria are in [docs/PRD.md](docs/PRD.md); the evidence that each criterion holds is in [docs/acceptance.md](docs/acceptance.md).

## Prerequisites

- Docker (Dev Services and the compose stack both need it).
- JDK 17 or later to start Gradle. The first build downloads JDK 25 through the Gradle toolchain.
- Node.js and npm for the front end.
- `curl`, `jq` and `docker compose` for the scripts.

## Run the whole system

Build the images, then start the stack. Use one tag for all four application images and the front end:

```bash
./gradlew build -Dquarkus.container-image.build=true -Dquarkus.container-image.tag=0.1.0-SNAPSHOT
docker build -t message-delivery/frontend:0.1.0-SNAPSHOT frontend
docker compose -f infra/docker-compose.yml --profile full up -d --wait
```

Then open the front end at <http://localhost:3000>. Submit a Message: the page shows its Message ID, and the Message is stored as `DELIVERED` in MongoDB and logged by the Subscriber.

Check it end to end:

```bash
scripts/smoke-test.sh          # one Message through the whole pipeline (AC-1, AC-2)
scripts/failure-scenarios.sh   # retries, 4xx, broker down and recovery (AC-3, AC-4, AC-5)
cd frontend && PLAYWRIGHT_BASE_URL=http://localhost:3000 npm run test:e2e   # UI happy path
```

`failure-scenarios.sh` changes the Subscriber's fail mode and restores it on exit. The scripts start nothing; they need the stack up.

Stop it with `docker compose -f infra/docker-compose.yml --profile full down`. Add `-v` to remove the data volumes too.

### Default ports

| Service | Host port | Variable in `infra/.env` |
|---|---|---|
| Front end | 3000 | `FRONTEND_PORT` |
| BFF | 8080 | `BFF_PORT` |
| RabbitMQ AMQP / management | 5672 / 15672 | `RABBITMQ_AMQP_PORT` / `RABBITMQ_UI_PORT` |
| MongoDB | 27017 | `MONGODB_PORT` |
| Kibana | 5601 | `KIBANA_PORT` |
| Grafana (user `admin`, password from `GRAFANA_ADMIN_PASSWORD`) | 3001 | `GRAFANA_PORT` |
| Prometheus | 9090 | `PROMETHEUS_PORT` |
| Elasticsearch | 9200 | `ELASTICSEARCH_PORT` |

The Message Processor (8081) and the Subscriber (8082) have no published port; the compose network reaches them by name. Infrastructure ports bind to `127.0.0.1` only.

To run a second stack beside this one (another worktree, for example), copy `infra/.env.example` to `infra/.env` and change `COMPOSE_PROJECT_NAME`, the host ports and `APP_IMAGE_TAG`.

## Develop one service

Each Quarkus service runs in dev mode with no manual infrastructure. Quarkus Dev Services start RabbitMQ, MongoDB and a Grafana LGTM container:

```bash
./gradlew :bff:quarkusDev
./gradlew :message-processor:quarkusDev
./gradlew :subscriber-service:quarkusDev
(cd frontend && npm install && npm run dev)   # front end on :3000
```

The first dev start pulls the Dev Services images and can take a few minutes. Set `QUARKUS_HTTP_PORT` to run a service on another port.

## Build and test

```bash
./gradlew build                 # compile and test all services (Docker must run)
./gradlew :<service>:test       # one service
(cd frontend && npm test && npm run lint && npm run build)
```

Native executables are opt-in. They are built with GraalVM in a container and need about 6 GB of Docker memory per service; stop other stacks first if Docker has less.

```bash
./gradlew :bff:build -Dquarkus.native.enabled=true -Dquarkus.native.container-build=true -Dquarkus.package.jar.enabled=false
```

To also build the image, add `-Dquarkus.container-image.build=true -Dquarkus.container-image.tag=<tag>`. Use a tag that differs from the JVM images, which share the name `message-delivery/<service>`.

The tests have three layers. Unit tests check pure logic with no containers. Service integration tests (`@QuarkusTest`) use real RabbitMQ and MongoDB from Dev Services, with neighbouring services faked. The whole-system checks are the scripts and the Playwright test above. See [docs/specs.md#s15-testing](docs/specs.md#s15-testing).

## Kubernetes (local kind)

S18: the whole system on a local kind cluster, without observability.

```bash
kind create cluster --name message-delivery --wait 120s   # once
scripts/k8s-deploy.sh                                     # build, load, apply, wait for ready
scripts/k8s-smoke-test.sh                                 # one Message end to end (AC-1, AC-2)
kubectl -n message-delivery port-forward svc/frontend 3000:3000   # optional: open http://localhost:3000
```

After a change to one service, deploy just that one and test again:

```bash
scripts/k8s-deploy.sh subscriber-service                  # or bff, message-processor, frontend
scripts/k8s-smoke-test.sh
```

`k8s-deploy.sh` builds the named images (all four when none are named) with `APP_IMAGE_TAG` (default `0.1.0-SNAPSHOT`), loads them into kind, applies `infra/k8s`, restarts the named Deployments and waits for every workload to roll out. The infra images (RabbitMQ, MongoDB, busybox) are pulled and loaded once, when the node does not have them. Gradle builds with `clean` and `--no-build-cache`: a cached build can skip the image step and leave the old image under the tag.

Delete everything with `kind delete cluster --name message-delivery`.

## Where things are

```
bff/  message-processor/  subscriber-service/   Quarkus services (api, domain, infra packages)
frontend/                                       Next.js front end
infra/                                          compose file, Kubernetes manifests (infra/k8s), OTel Collector, Grafana, Prometheus, Tempo, Kibana
scripts/                                        smoke tests (compose, kind), Kubernetes deploy, failure scenarios, DLQ redrive, next roadmap items, sync
docs/                                           PRD, design, specs, roadmap, acceptance checklist, ADRs
GLOSSARY.md                                     domain terms; code, logs and docs use them
```

Contributors and AI agents: read [AGENTS.md](AGENTS.md) before changing anything. It holds the per-item workflow, the logging and PII rules, and the definition of done.

## Operating notes

- **Phone numbers are masked in logs.** Each service has one masking function, and the logs show `+55119****8888`, never the raw number. Message text appears only inside the Subscriber's CloudEvent log line.
- **Delivery is at least once.** A redelivered Message can reach the Subscriber twice with the same CloudEvent `id`. See [docs/design.md](docs/design.md#23-redelivery).
- **Failed Messages wait in `messages.dlq`.** Redrive them after the cause is fixed with `scripts/redrive-dlq.sh` (see [docs/specs.md#s17-dlq-redrive-operator-script](docs/specs.md#s17-dlq-redrive-operator-script)).
- **Changed the RabbitMQ user or password?** Those apply only when the RabbitMQ volume is created. Run `down -v` first.
- **`docker compose ... up --wait` once exited with status 1** on a freshly created stack, with no error in its output; the same command passed on the next run. If it happens, run it again and check `docker compose ps -a`. The cause is not known yet (see the roadmap notes for M4.5).
- **Port already in use?** Change it in `infra/.env`; see the table above.
