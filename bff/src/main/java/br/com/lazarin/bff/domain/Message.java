package br.com.lazarin.bff.domain;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A Message after Submission (spec S1): both numbers normalized, texts
 * trimmed, identity and submission time assigned.
 *
 * <p>Every instance created by {@link #submit} satisfies spec S2 and S3, and
 * its {@code translatedText} is {@code null} (never blank) when absent. The
 * constructor does not re-check: later hops rebuild Messages that were
 * already validated here.
 *
 * @param messageId      the Message ID, a UUID v4 that never changes
 * @param source         normalized Source number, E.164
 * @param destination    normalized Destination number, E.164
 * @param originalText   1–1000 code points
 * @param translatedText 1–1000 code points, or {@code null} when absent
 * @param submittedAt    when the BFF accepted the Message (UTC instant)
 */
public record Message(
        UUID messageId,
        String source,
        String destination,
        String originalText,
        String translatedText,
        Instant submittedAt) {

    /** Maximum length of either text, in Unicode code points. */
    public static final int MAX_TEXT_LENGTH = 1000;

    /** Only the Message ID: the default record form would print raw phones and texts. */
    @Override
    public String toString() {
        return "Message[messageId=" + messageId + "]";
    }

    /**
     * The outcome of {@link #submit}: a valid Message, or every rule the
     * input violates (one entry per invalid field, in field order).
     */
    public sealed interface Submission {
        /** Input was valid. */
        record Accepted(Message message) implements Submission { }

        /** Input broke at least one rule; {@code errors} is never empty. */
        record Rejected(List<FieldError> errors) implements Submission { }
    }

    /**
     * Validates raw input and, if valid, creates the Message with a new
     * Message ID.
     *
     * @param clock          source of {@code submittedAt}
     * @param translatedText may be {@code null} or blank, both meaning absent
     */
    public static Submission submit(
            Clock clock,
            String source,
            String destination,
            String originalText,
            String translatedText) {
        List<FieldError> errors = new ArrayList<>();
        String src = normalizedPhone("source", source, errors);
        String dst = normalizedPhone("destination", destination, errors);
        String original = text("originalText", originalText, true, errors);
        String translated = text("translatedText", translatedText, false, errors);
        if (!errors.isEmpty()) {
            return new Submission.Rejected(List.copyOf(errors));
        }
        return new Submission.Accepted(new Message(
                UUID.randomUUID(),
                src,
                dst,
                original,
                translated,
                // MongoDB stores milliseconds; truncating here keeps every hop's value identical.
                clock.instant().truncatedTo(ChronoUnit.MILLIS)));
    }

    /** The E.164 number; {@code null} when invalid (an error is then recorded). */
    private static String normalizedPhone(String field, String raw, List<FieldError> errors) {
        Optional<PhoneNumber> parsed = PhoneNumber.parse(raw);
        if (parsed.isEmpty()) {
            errors.add(new FieldError(field, "must be a Brazilian mobile number, e.g. (11) 99999-8888"));
            return null;
        }
        return parsed.get().e164();
    }

    /** The trimmed text; {@code null} when absent, or when invalid (an error is then recorded). */
    private static String text(String field, String raw, boolean required, List<FieldError> errors) {
        String trimmed = raw == null ? "" : trim(raw);
        if (trimmed.isEmpty()) {
            if (required) {
                errors.add(new FieldError(field, "is required"));
            }
            return null;
        }
        // Only an unpaired surrogate shows up as a code point of this type; it has no UTF-8 form.
        if (trimmed.codePoints().anyMatch(c -> Character.getType(c) == Character.SURROGATE)) {
            errors.add(new FieldError(field, "contains invalid characters"));
            return null;
        }
        if (trimmed.codePointCount(0, trimmed.length()) > MAX_TEXT_LENGTH) {
            errors.add(new FieldError(field, "must have at most " + MAX_TEXT_LENGTH + " characters"));
            return null;
        }
        return trimmed;
    }

    /** Removes leading and trailing whitespace, including the non-breaking spaces {@code strip()} keeps. */
    private static String trim(String raw) {
        int start = 0;
        int end = raw.length();
        // Every space is a single UTF-16 unit, so scanning by char cannot split a surrogate pair.
        while (start < end && isSpace(raw.charAt(start))) {
            start++;
        }
        while (end > start && isSpace(raw.charAt(end - 1))) {
            end--;
        }
        return raw.substring(start, end);
    }

    private static boolean isSpace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }
}
