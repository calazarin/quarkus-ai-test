package br.com.lazarin.subscriber.domain;

import java.time.Instant;

/**
 * A Message as the Subscriber receives it in a Delivery (spec S1).
 *
 * <p>Invariant: every field except {@code translatedText} is present and
 * non-blank. The constructor rejects violations with
 * {@link InvalidMessageException}, so a {@code Message} in hand is always
 * complete. Phones are already in E.164 form: the BFF is the only place that
 * validates them, so they are not re-checked here.
 *
 * <p>A blank {@code translatedText} means absent and is normalized to
 * {@code null}.
 */
public record Message(
        String messageId,
        String source,
        String destination,
        String originalText,
        String translatedText,
        Instant submittedAt) {

    public Message {
        requirePresent("messageId", messageId);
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
