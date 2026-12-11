/**
 * Next.js calls `register` once when the server starts (S13). The SDK uses Node
 * APIs, so it loads only in the Node.js runtime, never at the edge.
 */
export async function register(): Promise<void> {
  if (process.env.NEXT_RUNTIME === "nodejs") {
    const { startTracing } = await import("./tracing.ts");
    startTracing();
  }
}
