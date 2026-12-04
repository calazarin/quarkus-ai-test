/**
 * The front end's only knowledge of the BFF: where it is and how it answers
 * (spec S4). Server side only; the browser never calls the BFF.
 */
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
 * (required) and `BFF_TIMEOUT_MS` (default 10000).
 *
 * @throws Error if `BFF_URL` is not set
 */
export async function submitToBff(draft: Draft): Promise<SubmissionOutcome> {
  const baseUrl = process.env.BFF_URL;
  if (!baseUrl) {
    throw new Error("BFF_URL is not set");
  }
  try {
    const response = await fetch(new URL("/api/messages", baseUrl), {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(draft),
      cache: "no-store",
      signal: AbortSignal.timeout(Number(process.env.BFF_TIMEOUT_MS || DEFAULT_TIMEOUT_MS)),
    });
    const outcome = interpret(response.status, await response.text());
    if (outcome.status === "unavailable") {
      // The status only: a response body could echo phone numbers or texts.
      console.error(`Submission failed: unusable BFF response, HTTP ${response.status}`);
    }
    return outcome;
  } catch (failure) {
    console.error(`Submission failed: BFF unreachable (${failure instanceof Error ? failure.name : "unknown"})`);
    return { status: "unavailable" };
  }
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
