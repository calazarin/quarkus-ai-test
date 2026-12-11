/**
 * Starts the front end's trace export (specs S12, S13; ADR-0003). Traces go over
 * OTLP gRPC to the OTel Collector, whose address comes from
 * `OTEL_EXPORTER_OTLP_ENDPOINT`. Without that variable nothing starts, so
 * `next dev` without a Collector stays quiet.
 */
import { NodeSDK } from "@opentelemetry/sdk-node";
import { OTLPTraceExporter } from "@opentelemetry/exporter-trace-otlp-grpc";
import { BatchSpanProcessor } from "@opentelemetry/sdk-trace";

export function startTracing(): void {
  if (!process.env.OTEL_EXPORTER_OTLP_ENDPOINT) {
    return;
  }
  new NodeSDK({
    serviceName: "frontend",
    spanProcessors: [new BatchSpanProcessor({ exporter: new OTLPTraceExporter() })],
    // Traces only: with no readers, the SDK starts no metrics exporter aimed at localhost.
    metricReaders: [],
  }).start();
}
