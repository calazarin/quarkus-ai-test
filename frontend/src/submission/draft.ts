/**
 * What a person typed into the Submission form, and the quick checks made on
 * it in the browser (spec S13). Nothing here is normalized or authoritative:
 * the BFF validates every Submission again and has the final say.
 */

/** The inputs of a Submission, in form order. Names are those of spec S1. */
export const DRAFT_FIELDS = ["source", "destination", "originalText", "translatedText"] as const;

/** The inputs of a Submission, as typed. */
export type Draft = Record<(typeof DRAFT_FIELDS)[number], string>;

/** At most one message per invalid field, readable by the person who typed it. */
export type FieldErrors = Partial<Record<keyof Draft, string>>;

const PHONE_SEPARATORS = /[\s()\-.]/g;
// Shape only: which area codes (DDD) exist is left to the BFF, so the list lives in one place.
const MOBILE_NUMBER = /^(\+55|55(?=\d{11}$))?[1-9][1-9]9\d{8}$/;
const MAX_TEXT_LENGTH = 1000;
// What the BFF trims (S3). Not `trim()`: it also removes U+FEFF and keeps U+001C–U+001F,
// and the browser must never be stricter than the BFF.
const SPACE = /[\t-\r\u001c-\u001f\p{Z}]/u;

/** Reads the Draft from the posted form; a missing input reads as empty. */
export function readDraft(form: FormData): Draft {
  const entries = DRAFT_FIELDS.map((name) => {
    const value = form.get(name);
    // A posted form encodes a line break as CRLF, which would count as two characters.
    return [name, typeof value === "string" ? value.replaceAll("\r\n", "\n") : ""];
  });
  return Object.fromEntries(entries) as Draft;
}

/**
 * The errors that can be told without asking the BFF (specs S2 and S3). An
 * empty result does not mean the Draft is valid, only that it is worth sending.
 */
export function checkDraft(draft: Draft): FieldErrors {
  const errors: FieldErrors = {};
  for (const field of ["source", "destination"] as const) {
    if (!MOBILE_NUMBER.test(draft[field].replace(PHONE_SEPARATORS, ""))) {
      errors[field] = "must be a Brazilian mobile number, e.g. (11) 99999-8888";
    }
  }
  for (const field of ["originalText", "translatedText"] as const) {
    const length = trimmedLength(draft[field]);
    if (length === 0 && field === "originalText") {
      errors[field] = "is required";
    } else if (length > MAX_TEXT_LENGTH) {
      errors[field] = `must have at most ${MAX_TEXT_LENGTH} characters`;
    }
  }
  return errors;
}

/** Length in code points, not UTF-16 units, ignoring surrounding space. */
function trimmedLength(text: string): number {
  const characters = [...text];
  const first = characters.findIndex((c) => !SPACE.test(c));
  return first < 0 ? 0 : characters.findLastIndex((c) => !SPACE.test(c)) - first + 1;
}
