package br.com.lazarin.processor.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * What the Processor has recorded about one Message (spec S16): its status and
 * timeline, never its phone numbers or texts.
 *
 * <p>Invariant: {@code deliveredAt} is non-null exactly when {@code status} is
 * {@link MessageStatus#DELIVERED}.
 */
public record MessageRecord(
        UUID messageId,
        MessageStatus status,
        int attempts,
        Instant submittedAt,
        Instant receivedAt,
        Instant deliveredAt) {
}
