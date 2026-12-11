import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  output: "standalone",
  // The OTLP gRPC exporter (src/tracing.ts) fails when Next bundles its own copy of gRPC: "Channel credentials must be a ChannelCredentials object".
  serverExternalPackages: ["@grpc/grpc-js"],
  // `next dev` would otherwise log Server Action arguments, and those hold raw phone numbers.
  logging: { serverFunctions: false },
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
      },
    },
  },
};

export default nextConfig;
