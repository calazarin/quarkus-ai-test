# Inspecting the system locally

How to reach the UIs and data stores when the full stack runs under Docker Compose on your machine. Ports come from `infra/docker-compose.yml`; override them in `infra/.env` (see `infra/.env.example`). All published ports bind to `127.0.0.1`.

Start the stack first:

```bash
scripts/start-local.sh            # starts the full stack, waits until healthy, prints the URLs
scripts/start-local.sh --build    # same, after rebuilding the images (slow: runs the Gradle tests)
```

`start-local.sh` only starts existing images. After a front-end change, use `--build`, or rebuild just the front end and recreate its container:

```bash
docker build -t message-delivery/frontend:0.1.0-SNAPSHOT frontend
docker compose -f infra/docker-compose.yml --profile full up -d --force-recreate frontend
```

It exits `1` when a container is unhealthy or the wait exceeds `START_TIMEOUT_SECONDS` (default 600).

Stop the stack with:

```bash
scripts/stop-local.sh             # stops and removes containers, keeps data volumes
scripts/stop-local.sh --purge     # also deletes the data volumes (MongoDB, RabbitMQ, Elasticsearch, Grafana)
```

To run only the backends (RabbitMQ, MongoDB, Elasticsearch, Kibana, Prometheus, Tempo, Grafana, OTel Collector) without the application containers, use `--profile infra` with compose directly:

```bash
docker compose -f infra/docker-compose.yml --profile infra up -d --wait
```

## Ports and credentials

| Service | URL / address | Login | Profile |
|---|---|---|---|
| Front end | http://localhost:3000 | none | `full` |
| BFF | http://localhost:8080 | none | `full` |
| RabbitMQ management UI | http://localhost:15672 | `RABBITMQ_USERNAME` / `RABBITMQ_PASSWORD` (default `message-delivery` / `message-delivery`) | `infra`, `full` |
| Kibana | http://localhost:5601 | none (Elasticsearch security is off, local only) | `infra`, `full` |
| Grafana | http://localhost:3001 | `admin` / `GRAFANA_ADMIN_PASSWORD` (default `admin`) | `infra`, `full` |
| Prometheus | http://localhost:9090 | none | `infra`, `full` |
| MongoDB | `mongodb://127.0.0.1:27017/message_delivery` | none | `infra`, `full` |
| Elasticsearch | http://localhost:9200 | none | `infra`, `full` |

Grafana is on 3001 because the front end holds 3000. The Processor (8081) and Subscriber (8082) are not published; they are reachable only on the compose network. Tempo's HTTP port is not published; read traces through Grafana.

If a default port is taken, set the matching variable in `infra/.env`, for example `KIBANA_PORT=5602`, and restart the stack. If you change `GRAFANA_ADMIN_PASSWORD` after Grafana first started, the password in the volume does not change; recreate `grafana-data` with `down -v`.

## Logs

Logs from all services go to Elasticsearch through the OTel Collector. Kibana is the place to read them.

1. Open Kibana at http://localhost:5601.
2. Use Discover with the logs data view (index `logs-generic-default`).
3. Search by Message ID, for example `messageId: "<uuid>"`. The field is top-level, so the BFF, Processor and Subscriber lines for one Message all match.

The one-shot `kibana-init` container imports the saved search "Message log stream" and the "Message pipeline" dashboard (log stream filtered by `messageId`, error count per service, Delivery outcome counts). Look there first.

Every Message-related line carries `messageId`. The Message ID is also the `id` of the Subscriber's CloudEvent, so searching one ID shows the whole path.

### Subscriber Service output

The Subscriber logs each received Delivery ("Delivery received") and the CloudEvent built from it. Two ways to read those lines directly:

```bash
# Container stdout (full profile only)
docker compose -f infra/docker-compose.yml --profile full logs -f subscriber-service
```

In Kibana, filter to `service.name: subscriber-service` (or the service field your data view shows) after searching the Message ID.

In `quarkusDev`, the Subscriber writes to the terminal running `./gradlew :subscriber-service:quarkusDev`.

## Metrics and traces

Grafana (http://localhost:3001) has the Prometheus and Tempo datasources and one provisioned dashboard per service: `BFF`, `Message Processor`, `Subscriber Service`. Traces for a Submission span front end, BFF, Processor and Subscriber; search them in Explore with the Tempo datasource.

## MongoDB

Database `message_delivery`, collection `messages`. The `_id` is the Message ID. Fields: `status` (`RECEIVED`, `DELIVERED`, `FAILED`), `attempts`, `submittedAt`, `receivedAt`, `deliveredAt` (only when DELIVERED), and `translatedText` (absent when there is none). Spec: `docs/specs.md` S7.

Open a shell in the container (no host install needed):

```bash
docker compose -f infra/docker-compose.yml --profile infra exec mongodb mongosh message_delivery --quiet
```

Or from the host, after `brew install mongosh`:

```bash
mongosh "mongodb://127.0.0.1:27017/message_delivery"
```

MongoDB Compass accepts the same URI.

Example queries:

```js
// latest 10 Messages
db.messages.find().sort({ receivedAt: -1 }).limit(10)

// one Message by ID
db.messages.findOne({ _id: "<messageId>" })

// failed Messages
db.messages.find({ status: "FAILED" })

// count per status
db.messages.aggregate([{ $group: { _id: "$status", count: { $sum: 1 } } }])

// Messages that needed retries (more than one Attempt)
db.messages.find({ attempts: { $gt: 1 } })
```

The index `{status: 1, receivedAt: -1}` is created when the Processor starts.

## RabbitMQ

The management UI at http://localhost:15672 shows queues and exchanges. Failed Messages wait in the dead-letter queue `messages.dlq`; inspect them there and redrive from the UI if needed.

## Quick checks

- Submit a Message in the front end at http://localhost:3000, note the Message ID shown.
- Mongo: `db.messages.findOne({ _id: "<messageId>" })` should show `status: "DELIVERED"` within seconds.
- Subscriber: `docker compose ... logs subscriber-service` shows a CloudEvent with `id` equal to the Message ID.
- Kibana: searching the Message ID returns lines from `bff`, `message-processor` and `subscriber-service`.
