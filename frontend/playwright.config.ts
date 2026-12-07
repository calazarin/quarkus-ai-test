import { defineConfig, devices } from "@playwright/test";

// Runs against a stack that is already up (compose `full`, or `npm run dev`).
// Nothing is started here: a missing server fails the run.
export default defineConfig({
  testDir: "e2e",
  outputDir: "test-results",
  reporter: [["list"]],
  use: {
    baseURL: process.env.PLAYWRIGHT_BASE_URL ?? "http://localhost:3000",
    trace: "retain-on-failure",
  },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
});
