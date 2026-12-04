"use server";

import { submitToBff, type SubmissionOutcome } from "./bff.ts";
import { readDraft, type Draft } from "./draft.ts";

/** The form after a Submission: the outcome, and what to put back in the inputs. */
export type FormState = {
  outcome: SubmissionOutcome;
  /** The submitted Draft, so it can be corrected or resent; absent once accepted. */
  draft?: Draft;
};

/** Server Action behind the Submission form. */
export async function submitMessage(_previous: FormState | null, form: FormData): Promise<FormState> {
  const draft = readDraft(form);
  const outcome = await submitToBff(draft);
  return outcome.status === "accepted" ? { outcome } : { outcome, draft };
}
