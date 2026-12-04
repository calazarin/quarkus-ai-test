/**
 * What a person typed into the Submission form, and the quick checks made on
 * it in the browser (spec S13). Nothing here is normalized or authoritative:
 * the BFF validates every Submission again and has the final say.
 */

/** The four inputs of a Submission, as typed. Field names are those of spec S1. */
export type Draft = {
  source: string;
  destination: string;
  originalText: string;
  translatedText: string;
};

/** At most one message per invalid field, readable by the person who typed it. */
export type FieldErrors = Partial<Record<keyof Draft, string>>;

const PHONE_SEPARATORS = /[\s()\-.]/g;
// Shape only: which area codes (DDD) exist is left to the BFF, so the list lives in one place.
const MOBILE_NUMBER = /^(\+55|55(?=\d{11}$))?[1-9][1-9]9\d{8}$/;
const MAX_TEXT_LENGTH = 1000;

/** Reads the Draft from the posted form; a missing input reads as empty. */
export function readDraft(form: FormData): Draft {
  const read = (name: keyof Draft) => {
    const value = form.get(name);
    // A posted form encodes a line break as CRLF, which would count as two characters.
    return typeof value === "string" ? value.replaceAll("\r\n", "\n") : "";
  };
  return {
    source: read("source"),
    destination: read("destination"),
    originalText: read("originalText"),
    translatedText: read("translatedText"),
  };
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
    const length = [...draft[field].trim()].length; // code points, not UTF-16 units
    if (length === 0 && field === "originalText") {
      errors[field] = "is required";
    } else if (length > MAX_TEXT_LENGTH) {
      errors[field] = `must have at most ${MAX_TEXT_LENGTH} characters`;
    }
  }
  return errors;
}
