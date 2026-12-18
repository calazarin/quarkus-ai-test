/**
 * Shows a phone number as the person types it (spec S13): digits are kept and
 * everything else is dropped, and the rest is put in the mobile shape
 * `(DD) 9XXXX-XXXX`. The person does not have to type the parentheses, the
 * space or the hyphen. Only the display changes: the BFF still validates and
 * normalizes the number (S2), and nothing here rejects input.
 */

const MAX_DIGITS = 11;
const COUNTRY_CODE = "55";

/** The text to show, and where the caret goes in it. */
export type MaskedPhone = { value: string; caret: number };

/**
 * Masks what the person has typed, with the caret where it was. The caret is
 * kept after the same digit it was after, so editing in the middle works.
 * A `55` prefix is taken as the country code only when the input holds more
 * than 11 digits, because `55` is also a valid DDD.
 */
export function maskPhone(raw: string, caret: number = raw.length): MaskedPhone {
  let digits = raw.replace(/\D/g, "");
  let digitsBeforeCaret = raw.slice(0, caret).replace(/\D/g, "").length;
  if (digits.length > MAX_DIGITS && digits.startsWith(COUNTRY_CODE)) {
    digits = digits.slice(COUNTRY_CODE.length);
    digitsBeforeCaret = Math.max(0, digitsBeforeCaret - COUNTRY_CODE.length);
  }
  digits = digits.slice(0, MAX_DIGITS);
  const value = format(digits);
  return { value, caret: caretAfterDigit(value, Math.min(digitsBeforeCaret, digits.length)) };
}

function format(digits: string): string {
  if (digits.length === 0) return "";
  if (digits.length <= 2) return `(${digits}`;
  const area = `(${digits.slice(0, 2)})`;
  const subscriber = digits.slice(2);
  if (subscriber.length <= 5) return `${area} ${subscriber}`;
  return `${area} ${subscriber.slice(0, 5)}-${subscriber.slice(5)}`;
}

/** Index just after the n-th digit of the text, or 0 when n is 0. */
function caretAfterDigit(text: string, n: number): number {
  if (n === 0) return 0;
  let seen = 0;
  for (let index = 0; index < text.length; index++) {
    if (/\d/.test(text[index])) {
      seen++;
      if (seen === n) return index + 1;
    }
  }
  return text.length;
}
