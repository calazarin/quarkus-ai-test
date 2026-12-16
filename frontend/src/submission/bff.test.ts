import assert from "node:assert/strict";
import { createServer, type IncomingMessage, type ServerResponse } from "node:http";
import type { AddressInfo } from "node:net";
import { after, afterEach, before, beforeEach, describe, it, mock } from "node:test";
import { trace } from "@opentelemetry/api";
import { NodeSDK } from "@opentelemetry/sdk-node";
import { InMemorySpanExporter, SimpleSpanProcessor } from "@opentelemetry/sdk-trace";
import { submitToBff } from "./bff.ts";
import type { Draft } from "./draft.ts";

const draft: Draft = {
  source: "(11) 99999-8888",
  destination: "21988887777",
  originalText: "Olá",
  translatedText: "",
};

type Reply = (request: IncomingMessage, body: string, response: ServerResponse) => void;

function answer(status: number, body: string): Reply {
  return (_request, _body, response) => {
    response.writeHead(status, { "Content-Type": "application/json" }).end(body);
  };
}

describe("submitToBff (S4, S13)", () => {
  let reply: Reply;
  let url: string;
  let seenHeaders: IncomingMessage["headers"] = {};
  const logged: string[] = [];
  const bff = createServer((request, response) => {
    let body = "";
    request.setEncoding("utf8");
    request.on("data", (chunk) => (body += chunk));
    request.on("end", () => {
      seenHeaders = request.headers;
      reply(request, body, response);
    });
  });

  before(async () => {
    await new Promise<void>((resolve) => bff.listen(0, "127.0.0.1", resolve));
    url = `http://127.0.0.1:${(bff.address() as AddressInfo).port}`;
  });
  after(() => {
    bff.closeAllConnections();
    bff.close();
  });
  beforeEach(() => {
    process.env.BFF_URL = url;
    process.env.BFF_SUBMITTER_PASSWORD = "submitter";
    delete process.env.BFF_TIMEOUT_MS;
    logged.length = 0;
    mock.method(console, "error", (...parts: unknown[]) => logged.push(parts.map(String).join(" ")));
  });
  afterEach(() => mock.restoreAll());

  it("posts the draft as JSON to /api/messages and returns the Message ID on 202", async () => {
    let seen: unknown;
    reply = (request, body, response) => {
      seen = [request.method, request.url, request.headers["content-type"], JSON.parse(body)];
      answer(202, '{"messageId":"7f0c"}')(request, body, response);
    };

    assert.deepEqual(await submitToBff(draft), { status: "accepted", messageId: "7f0c" });
    assert.deepEqual(seen, ["POST", "/api/messages", "application/json", draft]);
  });

  it("maps the 400 field errors to their fields", async () => {
    reply = answer(
      400,
      '{"errors":[{"field":"source","message":"bad number"},{"field":"originalText","message":"is required"}]}',
    );

    assert.deepEqual(await submitToBff(draft), {
      status: "rejected",
      errors: { source: "bad number", originalText: "is required" },
    });
  });

  it("keeps a 400 error about no form field as a form error", async () => {
    reply = answer(400, '{"errors":[{"field":"body","message":"is not readable"}]}');

    assert.deepEqual(await submitToBff(draft), { status: "rejected", errors: { form: "body: is not readable" } });
  });

  for (const [name, broken] of [
    ["503", answer(503, '{"error":"broker_unavailable"}')],
    ["500", answer(500, "boom")],
    ["202 without a Message ID", answer(202, "{}")],
    ["400 without field errors", answer(400, "<html>")],
    ["400 with an empty error list", answer(400, '{"errors":[]}')],
  ] as const) {
    it(`reports the BFF as unavailable on ${name}`, async () => {
      reply = broken;

      assert.deepEqual(await submitToBff(draft), { status: "unavailable" });
      assert.equal(logged.length, 1);
    });
  }

  it("reports the BFF as unavailable when it does not answer within BFF_TIMEOUT_MS", async () => {
    process.env.BFF_TIMEOUT_MS = "50";
    reply = () => {};

    assert.deepEqual(await submitToBff(draft), { status: "unavailable" });
  });

  it("reports the BFF as unavailable when nothing listens", async () => {
    process.env.BFF_URL = "http://127.0.0.1:1";

    assert.deepEqual(await submitToBff(draft), { status: "unavailable" });
  });

  it("logs no phone number or text, even when the BFF echoes them", async () => {
    reply = (request, body, response) => answer(500, body)(request, body, response);

    await submitToBff(draft);

    assert.equal(logged.length, 1);
    assert.doesNotMatch(logged.join("\n"), /99999|98888|Olá/);
  });

  it("keeps a path prefix of BFF_URL", async () => {
    process.env.BFF_URL = `${url}/gateway`;
    let path: string | undefined;
    reply = (request, body, response) => {
      path = request.url;
      answer(202, '{"messageId":"7f0c"}')(request, body, response);
    };

    await submitToBff(draft);

    assert.equal(path, "/gateway/api/messages");
  });

  it("logs why the BFF could not be reached", async () => {
    process.env.BFF_URL = "http://bff.invalid";

    await submitToBff(draft);

    assert.match(logged.join("\n"), /ENOTFOUND|EAI_AGAIN/);
  });

  for (const timeout of ["10s", "-1", "0", "1.5"]) {
    it(`fails loudly when BFF_TIMEOUT_MS is "${timeout}"`, async () => {
      process.env.BFF_TIMEOUT_MS = timeout;

      await assert.rejects(submitToBff(draft), /BFF_TIMEOUT_MS/);
    });
  }

  it("fails loudly when BFF_URL is not configured", async () => {
    delete process.env.BFF_URL;

    await assert.rejects(submitToBff(draft), /BFF_URL/);
  });

  it("fails loudly when BFF_SUBMITTER_PASSWORD is not configured", async () => {
    delete process.env.BFF_SUBMITTER_PASSWORD;

    await assert.rejects(submitToBff(draft), /BFF_SUBMITTER_PASSWORD/);
  });

  it("presents the submitter login as HTTP Basic credentials", async () => {
    reply = answer(202, '{"messageId":"7f0c"}');

    await submitToBff(draft);

    assert.equal(seenHeaders.authorization, `Basic ${Buffer.from("submitter:submitter").toString("base64")}`);
  });

  it("logs no password when the BFF rejects the login", async () => {
    reply = answer(401, "");

    assert.deepEqual(await submitToBff(draft), { status: "unavailable" });

    assert.equal(logged.length, 1);
    assert.doesNotMatch(logged.join("\n"), /submitter/);
  });

  it("sends no traceparent when tracing is off", async () => {
    reply = answer(202, '{"messageId":"7f0c"}');

    await submitToBff(draft);

    assert.equal(seenHeaders.traceparent, undefined);
  });

  describe("with tracing on (S12)", () => {
    const exporter = new InMemorySpanExporter();
    const sdk = new NodeSDK({ metricReaders: [], spanProcessors: [new SimpleSpanProcessor({ exporter })] });
    before(() => sdk.start());
    after(() => sdk.shutdown());

    /** Runs one Submission inside its own span; returns the span's trace ID. */
    async function submitInSpan(): Promise<string> {
      let traceId = "";
      await trace.getTracer("test").startActiveSpan("submit", async (span) => {
        traceId = span.spanContext().traceId;
        await submitToBff(draft);
        span.end();
      });
      return traceId;
    }

    it("sends the traceparent of the active span, so the BFF joins its trace", async () => {
      reply = answer(202, '{"messageId":"7f0c"}');

      const traceId = await submitInSpan();

      assert.match(seenHeaders.traceparent as string, new RegExp(`^00-${traceId}-[0-9a-f]{16}-01$`));
    });

    it("logs the trace ID when the BFF cannot be reached", async () => {
      process.env.BFF_URL = "http://127.0.0.1:1";

      const traceId = await submitInSpan();

      assert.match(logged.join("\n"), new RegExp(`trace ${traceId}$`, "m"));
    });
  });
});
