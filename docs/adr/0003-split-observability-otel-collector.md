# Split observability: logs to Elasticsearch/Kibana, metrics and traces to Grafana, via one OTel Collector

The requirements place logs in Kibana and metrics in Grafana. All services export every signal over OTLP: Quarkus `quarkus-opentelemetry` + `quarkus-micrometer-opentelemetry`, and the OTel SDK in Next.js. They all export to a single OpenTelemetry Collector. The Collector routes logs to Elasticsearch (viewed in Kibana), metrics to Prometheus and traces to Tempo (both viewed in Grafana). Services never know the backends, so swapping or adding a backend is a Collector config change. Everything runs as local containers; no SaaS subscription is involved.

## Considered Options

- **Loki for logs (single Grafana stack).** Simpler, but it contradicts the Kibana requirement.
- **Filebeat tailing container stdout.** Decouples logging from the app, but loses the trace and log correlation that OTLP gives for free, and adds a second shipping path.
- **Services exporting directly to each backend.** Rejected: backend details would leak into every service.

## Consequences

- `quarkus dev` uses the Quarkus LGTM Dev Service (Grafana only). The Kibana path exists in `docker compose --profile infra` and `full` (superseded in this part by [ADR-0004](0004-observability-backends-in-infra-profile.md)).
- Elasticsearch security is disabled locally. This is not a production setting.
