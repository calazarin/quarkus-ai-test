package br.com.lazarin.processor.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * A Message as the Processor receives it from the broker (spec S1).
 *
 * <p>Invariant: {@code messageId} is a UUID v4 and every other field except
 * {@code translatedText} is present and non-blank. The constructor rejects
 * violations with {@link InvalidMessageException}. Phones and texts are not
 * re-validated: the BFF is the only place that applies specs S2 and S3.
 *
 * <p>A blank {@code translatedText} means absent and is normalized to
 * {@code null}.
 */
public record Message(
        UUID messageId,
        String source,
        String destination,
        String originalText,
        String translatedText,
        Instant submittedAt) {

    public Message {
        if (messageId == null || messageId.version() != 4) {
            throw new InvalidMessageException("messageId must be a UUID v4");
        }
        requirePresent("source", source);
        requirePresent("destination", destination);
        requirePresent("originalText", originalText);
        if (submittedAt == null) {
            throw new InvalidMessageException("submittedAt is required");
        }
        if (translatedText != null && translatedText.isBlank()) {
            translatedText = null;
        }
    }

    /** Only the id: the default record form would print raw phones and texts. */
    @Override
    public String toString() {
        return "Message[messageId=" + messageId + "]";
    }

    private static void requirePresent(String field, String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidMessageException(field + " is required");
        }
    }
}
