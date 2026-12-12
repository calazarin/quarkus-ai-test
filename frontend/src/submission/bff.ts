/**
 * The front end's only knowledge of the BFF: where it is and how it answers
 * (spec S4). Server side only; the browser never calls the BFF.
 */
import { context, isSpanContextValid, propagation, trace } from "@opentelemetry/api";
import { DRAFT_FIELDS, type Draft, type FieldErrors } from "./draft.ts";

/** What the BFF found wrong; `form` holds what concerns no single field. */
export type RejectionErrors = FieldErrors & { form?: string };

/** What became of a Draft handed to the BFF. */
export type SubmissionOutcome =
  /** The system has durably accepted the Message. */
  | { status: "accepted"; messageId: string }
  /** Invalid input. */
  | { status: "rejected"; errors: RejectionErrors }
  /**
   * No usable answer: worth trying again. After a timeout the Message may
   * nevertheless have been accepted.
   */
  | { status: "unavailable" };

// Longer than the BFF's publish confirm timeout (5 s), so its own 503 arrives first.
const DEFAULT_TIMEOUT_MS = 10_000;

/**
 * Submits the Draft. Configured by the server environment: `BFF_URL`
 * (required; may carry a path prefix) and `BFF_TIMEOUT_MS` (a positive whole
 * number, default 10000).
 *
 * @throws Error if either variable is misconfigured
 */
export async function submitToBff(draft: Draft): Promise<SubmissionOutcome> {
  const endpoint = messagesEndpoint();
  const timeout = timeoutMillis();
  // No traceparent unless tracing is on.
  const headers: Record<string, string> = { "Content-Type": "application/json" };
  propagation.inject(context.active(), headers);
  const submissionTrace = traceId();
  try {
    const response = await fetch(endpoint, {
      method: "POST",
      headers,
      body: JSON.stringify(draft),
      cache: "no-store",
      signal: AbortSignal.timeout(timeout),
    });
    const outcome = interpret(response.status, await response.text());
    if (outcome.status === "unavailable") {
      // The status only: a response body could echo phone numbers or texts.
      console.error(
        `Submission failed: unusable BFF response, HTTP ${response.status}; showing try-again banner, trace ${submissionTrace}`,
      );
    }
    return outcome;
  } catch (failure) {
    console.error(
      `Submission failed: BFF unreachable (${reason(failure)}); showing try-again banner, trace ${submissionTrace}`,
    );
    return { status: "unavailable" };
  }
}

/** The trace of the Submission, to find its spans; "none" when tracing is off. */
function traceId(): string {
  const spanContext = trace.getActiveSpan()?.spanContext();
  return spanContext && isSpanContextValid(spanContext) ? spanContext.traceId : "none";
}

function messagesEndpoint(): URL {
  const base = process.env.BFF_URL;
  if (!base) {
    throw new Error("BFF_URL is not set");
  }
  return new URL("api/messages", base.endsWith("/") ? base : `${base}/`);
}

function timeoutMillis(): number {
  const configured = process.env.BFF_TIMEOUT_MS;
  if (!configured) {
    return DEFAULT_TIMEOUT_MS;
  }
  if (!/^[1-9]\d*$/.test(configured)) {
    throw new Error(`BFF_TIMEOUT_MS is not a positive whole number: ${configured}`);
  }
  return Number(configured);
}

/** Names a fetch failure without its message, which is free text. */
function reason(failure: unknown): string {
  if (!(failure instanceof Error)) {
    return "unknown";
  }
  // fetch reports every network failure as a TypeError; the cause's code tells them apart.
  const code = (failure.cause as { code?: unknown } | undefined)?.code;
  return typeof code === "string" ? `${failure.name}, ${code}` : failure.name;
}

function interpret(status: number, text: string): SubmissionOutcome {
  const body = parseJson(text);
  if (status === 202 && typeof body?.messageId === "string") {
    return { status: "accepted", messageId: body.messageId };
  }
  if (status === 400 && Array.isArray(body?.errors) && body.errors.length > 0) {
    const errors: RejectionErrors = {};
    for (const { field, message } of body.errors as { field: string; message: string }[]) {
      const known = DRAFT_FIELDS.find((name) => name === field);
      if (known) {
        errors[known] = message;
      } else {
        errors.form = `${field}: ${message}`;
      }
    }
    return { status: "rejected", errors };
  }
  return { status: "unavailable" };
}

function parseJson(text: string): { messageId?: unknown; errors?: unknown } | null {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}
