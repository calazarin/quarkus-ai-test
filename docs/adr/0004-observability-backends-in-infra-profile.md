# Observability backends start with the `infra` profile

Supersedes the consequence in ADR-0003 that the Kibana path exists only in `docker compose --profile full`.

Elasticsearch, Kibana, the OTel Collector, Prometheus, Tempo and Grafana are in profile `infra` as well as `full` (S14). A developer who runs `infra` for RabbitMQ and MongoDB also gets the backends, so the log and trace views work while the application containers run from `quarkus dev`. The cost is memory: Elasticsearch is capped at 512 MB heap, and the other backends run on their defaults.

## Considered Options

- **Backends only in `full`.** Rejected: a developer who runs services from `quarkus dev` cannot look at logs in Kibana or traces in Grafana without a second command.
- **Separate `observability` profile.** Rejected for now: one more profile to remember, and `infra` is already documented as the local backing services.

## Consequences

- `docker compose --profile infra up --wait` starts more containers and waits on Elasticsearch health, which takes up to 60 s on a cold start.
- Dev Services in `quarkus dev` still run only the LGTM Grafana, as ADR-0003 says.
