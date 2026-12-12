/**
 * Next.js calls `register` once when the server starts (S13). The SDK uses Node
 * APIs, so it loads only in the Node.js runtime, never at the edge. Without a
 * Collector address the SDK is not loaded at all.
 */
export async function register(): Promise<void> {
  if (process.env.NEXT_RUNTIME === "nodejs" && process.env.OTEL_EXPORTER_OTLP_ENDPOINT) {
    const { startTracing } = await import("./tracing.ts");
    startTracing();
  }
}
