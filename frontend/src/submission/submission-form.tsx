"use client";

import { useActionState, useState, type FormEvent, type SubmitEvent } from "react";
import { submitMessage, type FormState } from "./actions.ts";
import { checkDraft, DRAFT_FIELDS, readDraft, type Draft, type FieldErrors } from "./draft.ts";
import { maskPhone } from "./phone-mask.ts";

type Appearance = { label: string; multiline?: boolean; optional?: boolean; phone?: boolean; placeholder?: string };

const APPEARANCE: Record<keyof Draft, Appearance> = {
  source: { label: "Source", phone: true, placeholder: "(11) 99999-8888" },
  destination: { label: "Destination", phone: true, placeholder: "(21) 98888-7777" },
  originalText: { label: "Original text", multiline: true },
  translatedText: { label: "Translated text", multiline: true, optional: true },
};

/**
 * Rewrites a phone field as the person types, so digits alone are enough
 * (spec S13). Runs on every input, paste included. The caret is moved only
 * when the text changed, so a selection survives typing that changes nothing.
 */
function maskPhoneField(event: FormEvent<HTMLInputElement | HTMLTextAreaElement>) {
  const input = event.currentTarget;
  const masked = maskPhone(input.value, input.selectionStart ?? input.value.length);
  if (masked.value !== input.value) {
    input.value = masked.value;
    input.setSelectionRange(masked.caret, masked.caret);
  }
}

/**
 * The Server Action, with a failure of the call itself (front end unreachable,
 * stale deployment, server error) answered like an unavailable BFF; otherwise
 * it would replace the page, and the input with it.
 */
async function submitKeepingInput(previous: FormState | null, form: FormData): Promise<FormState> {
  try {
    return await submitMessage(previous, form);
  } catch (failure) {
    // The name only: the message is free text and may echo input.
    console.error(`Submission failed: Server Action threw ${failure instanceof Error ? failure.name : "unknown"}`);
    return { outcome: { status: "unavailable" }, draft: readDraft(form) };
  }
}

/**
 * The form that submits a Message (spec S13). Input stays in place until the
 * Message is accepted; then the form empties and shows the Message ID.
 */
export function SubmissionForm() {
  const [state, formAction, pending] = useActionState(submitKeepingInput, null);
  const [localErrors, setLocalErrors] = useState<FieldErrors>({});

  // Preventing the default stops the Server Action.
  function check(event: SubmitEvent<HTMLFormElement>) {
    const errors = checkDraft(readDraft(new FormData(event.currentTarget)));
    setLocalErrors(errors);
    if (Object.keys(errors).length > 0) {
      event.preventDefault();
    }
  }

  // While the browser's own checks fail, an earlier failure is out of date. A
  // Message ID never is: it stays until the next Submission.
  const superseded = Object.keys(localErrors).length > 0 && state?.outcome.status !== "accepted";
  const outcome = pending || superseded ? undefined : state?.outcome;
  const bffErrors = outcome?.status === "rejected" ? outcome.errors : undefined;
  const errors: FieldErrors = bffErrors ?? localErrors;

  return (
    // React resets a form once its action completes, to the default values:
    // the returned draft, or empty after an accepted Submission.
    <form action={formAction} onSubmit={check} noValidate className="flex flex-col gap-4">
      {outcome?.status === "accepted" && <Accepted key={outcome.messageId} messageId={outcome.messageId} />}
      {outcome?.status === "unavailable" && (
        <Banner>The Message could not be submitted right now. Please try again.</Banner>
      )}
      {bffErrors?.form && <Banner>{bffErrors.form}</Banner>}

      {DRAFT_FIELDS.map((name) => {
        const { label, multiline, optional, phone, placeholder } = APPEARANCE[name];
        const error = errors[name];
        const Input = multiline ? "textarea" : "input";
        return (
          <div key={name} className="flex flex-col gap-1">
            <label htmlFor={name} className="font-medium">
              {label}
              {optional && <span className="font-normal text-zinc-500"> (optional)</span>}
            </label>
            <Input
              id={name}
              name={name}
              defaultValue={state?.draft?.[name] ?? ""}
              placeholder={placeholder}
              readOnly={pending}
              required={!optional}
              rows={multiline ? 3 : undefined}
              inputMode={multiline ? undefined : "tel"}
              onInput={phone ? maskPhoneField : undefined}
              aria-invalid={error ? true : undefined}
              aria-describedby={error ? `${name}-error` : undefined}
              className="rounded border border-zinc-300 bg-transparent px-3 py-2 aria-invalid:border-red-600 dark:border-zinc-700"
            />
            {error && (
              <p id={`${name}-error`} role="alert" className="text-sm text-red-600 dark:text-red-400">
                {label} {error}
              </p>
            )}
          </div>
        );
      })}

      <button
        type="submit"
        disabled={pending}
        className="rounded bg-zinc-900 px-4 py-2 font-medium text-white disabled:opacity-50 dark:bg-zinc-100 dark:text-zinc-900"
      >
        {pending ? "Submitting…" : "Submit"}
      </button>
    </form>
  );
}

function Banner({ children }: { children: React.ReactNode }) {
  return (
    <p role="alert" className="rounded border border-red-600 px-3 py-2 text-red-700 dark:text-red-300">
      {children}
    </p>
  );
}

function Accepted({ messageId }: { messageId: string }) {
  const [copyLabel, setCopyLabel] = useState("Copy");

  async function copy() {
    try {
      await navigator.clipboard.writeText(messageId);
      setCopyLabel("Copied");
    } catch (failure) {
      // No clipboard outside a secure context, or permission denied; the ID stays selectable.
      console.warn(`Copy failed: clipboard unavailable (${failure instanceof Error ? failure.name : "unknown"})`);
      setCopyLabel("Copy failed");
    }
  }

  return (
    <div role="status" className="flex flex-col gap-2 rounded border border-green-600 px-3 py-2">
      <p>Message accepted. Message ID:</p>
      <div className="flex flex-wrap items-center gap-2">
        <code className="break-all select-all">{messageId}</code>
        <button type="button" onClick={copy} className="rounded border border-zinc-400 px-2 py-1 text-sm">
          {copyLabel}
        </button>
      </div>
    </div>
  );
}
