/**
 * Starts the front end's trace export (specs S12, S13; ADR-0003). Traces go over
 * OTLP gRPC to the OTel Collector at `OTEL_EXPORTER_OTLP_ENDPOINT`. The caller
 * decides whether to start it (see instrumentation.ts).
 */
import { NodeSDK } from "@opentelemetry/sdk-node";
import { OTLPTraceExporter } from "@opentelemetry/exporter-trace-otlp-grpc";
import { BatchSpanProcessor } from "@opentelemetry/sdk-trace";

export function startTracing(): void {
  new NodeSDK({
    serviceName: "frontend",
    spanProcessors: [new BatchSpanProcessor({ exporter: new OTLPTraceExporter() })],
    // Traces only: with no readers, the SDK starts no metrics exporter aimed at localhost.
    metricReaders: [],
  }).start();
}
