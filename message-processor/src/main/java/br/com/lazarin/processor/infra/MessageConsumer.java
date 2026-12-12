package br.com.lazarin.processor.infra;

import br.com.lazarin.processor.domain.AttemptOutcome;
import br.com.lazarin.processor.domain.InvalidMessageException;
import br.com.lazarin.processor.domain.Message;
import br.com.lazarin.processor.domain.PhoneMask;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import io.smallrye.reactive.messaging.annotations.Blocking;
import io.smallrye.reactive.messaging.rabbitmq.IncomingRabbitMQMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

/**
 * Takes Messages off the broker (spec S6). Queue, topology, prefetch and
 * connection are configuration of the incoming channel.
 *
 * <p>A usable Message is logged as received and recorded, then one Attempt at
 * Delivery is made. A failed Attempt that may be retried is followed by a copy
 * on a retry queue (ADR-0005), and the Message is acknowledged once that copy is
 * confirmed. A Delivered Message is acknowledged after its status is stored. An
 * abandoned one is recorded as Failed and rejected to the dead-letter queue. An
 * unusable body, or a Message that cannot be recorded, is logged at ERROR and
 * rejected, which dead-letters it untouched.
 *
 * <p>Messages are handled as the prefetch allows, in no particular order. This
 * method never waits: a Message in backoff is a copy on a retry queue, so it
 * holds no worker thread and does not hold up the others. Every step logs under
 * its own {@link MessageIdScope}.
 */
@ApplicationScoped
public class MessageConsumer {

    private static final Logger LOG = Logger.getLogger(MessageConsumer.class);

    private final MessageStore store;
    private final SubscriberClient subscriber;
    private final RetrySchedule schedule;
    private final RetryQueues retries;

    MessageConsumer(MessageStore store, SubscriberClient subscriber, RetrySchedule schedule, RetryQueues retries) {
        this.store = store;
        this.subscriber = subscriber;
        this.schedule = schedule;
        this.retries = retries;
    }

    @Incoming("messages-in")
    @Blocking(ordered = false)
    CompletionStage<Void> consume(org.eclipse.microprofile.reactive.messaging.Message<byte[]> incoming) {
        Message message;
        try {
            message = MessageBody.parse(incoming.getPayload());
        } catch (InvalidMessageException unusable) {
            // The body cannot be trusted for an id; the AMQP property (spec S5) still can name the Message, when it does.
            try (MessageIdScope ignored = MessageIdScope.of(publishedId(incoming).map(UUID::toString).orElse(null))) {
                LOG.errorf("Message rejected to dead-letter queue: %s", unusable.getMessage());
                // Rejected while the scope is open: the connector logs a line of its own here.
                return incoming.nack(unusable);
            }
        }
        int attempt = RetryQueues.attemptsBefore(incoming) + 1;
        // A copy from a retry queue was recorded with its first Attempt, so only the first copy is recorded and logged as received.
        if (attempt == 1) {
            try (MessageIdScope ignored = MessageIdScope.of(message.messageId().toString())) {
                LOG.infof("Message received (source %s, destination %s)",
                        PhoneMask.mask(message.source()), PhoneMask.mask(message.destination()));
                try {
                    store.recordReceived(message);
                } catch (RecordingFailedException unrecorded) {
                    // No cause is attached: RecordingFailedException keeps the driver's cause out of the logs on purpose (spec S7, S11).
                    LOG.errorf("Message not recorded, rejected to dead-letter queue: %s", unrecorded.getMessage());
                    return incoming.nack(unrecorded);
                }
            }
        }
        try (MessageIdScope ignored = MessageIdScope.of(message.messageId().toString())) {
            CompletionStage<AttemptResult> attempted;
            try {
                attempted = subscriber.attempt(message, attempt);
            } catch (RuntimeException unstarted) {
                // The Attempt could not be made: the status stays RECEIVED, and the Message is rejected to the dead-letter queue.
                LOG.errorf(unstarted, "Could not start Attempt %d of Delivery to Subscriber; status stays RECEIVED, rejecting Message to dead-letter queue", attempt);
                return incoming.nack(unstarted);
            }
            byte[] body = incoming.getPayload();
            return attempted.thenCompose(result -> settle(message, body, attempt, result, incoming));
        }
    }

    /**
     * Decides what follows an Attempt: a retry copy when another Attempt is
     * allowed, otherwise the final outcome.
     */
    private CompletionStage<Void> settle(
            Message message,
            byte[] body,
            int attempt,
            AttemptResult result,
            org.eclipse.microprofile.reactive.messaging.Message<byte[]> incoming) {
        if (result.retryable() && schedule.retryAfter(attempt)) {
            return scheduleRetry(message, body, attempt, result, incoming);
        }
        return finish(message, attempt, result, incoming);
    }

    /**
     * Publishes the copy that follows a failed Attempt, then acknowledges the
     * Message it came from. If the copy cannot be published, the Delivery is
     * finished as abandoned instead, so the Message is never lost.
     */
    private CompletionStage<Void> scheduleRetry(
            Message message,
            byte[] body,
            int attempt,
            AttemptResult result,
            org.eclipse.microprofile.reactive.messaging.Message<byte[]> incoming) {
        UUID id = message.messageId();
        try (MessageIdScope ignored = MessageIdScope.of(id.toString())) {
            LOG.warnf(result.failure(),
                    "Could not deliver Message to Subscriber (Attempt %d of %d): %s; scheduling retry after about %d ms",
                    attempt, schedule.maxAttempts(), result.failure().getMessage(), schedule.baseDelayMillis(attempt));
        }
        CompletionStage<Void> published;
        try {
            published = retries.schedule(body, id, attempt);
        } catch (RuntimeException unpublished) {
            // Logged once, by finish(), as an abandoned Delivery whose cause is this failure.
            published = CompletableFuture.failedFuture(unpublished);
        }
        return published
                .handle((ignored, failure) -> {
                    if (failure == null) {
                        try (MessageIdScope ignoredScope = MessageIdScope.of(id.toString())) {
                            return incoming.ack();
                        }
                    }
                    return finish(message, attempt, new AttemptResult(AttemptOutcome.ABANDON,
                            new DeliveryFailedException("Could not schedule retry on the retry queues", failure)), incoming);
                })
                .thenCompose(Function.identity());
    }

    /**
     * Stores the outcome, then settles the broker message: acknowledged when
     * Delivered and stored, rejected to the dead-letter queue otherwise. The
     * MongoDB calls block, so they run on the worker pool, not on the thread
     * that received the Subscriber's answer.
     */
    private CompletionStage<Void> finish(
            Message message,
            int attempt,
            AttemptResult result,
            org.eclipse.microprofile.reactive.messaging.Message<byte[]> incoming) {
        return CompletableFuture.runAsync(() -> recordOutcome(message, attempt, result), Infrastructure.getDefaultWorkerPool())
                .handle((ignored, failure) -> {
                    try (MessageIdScope ignoredScope = MessageIdScope.of(message.messageId().toString())) {
                        if (failure != null) {
                            // Rejected, not requeued (ADR-0001). The DLQ keeps it for a redrive, which may deliver it again: at-least-once allows that.
                            return incoming.nack(failure instanceof CompletionException && failure.getCause() != null
                                    ? failure.getCause()
                                    : failure);
                        }
                        return result.delivered() ? incoming.ack() : incoming.nack(result.failure());
                    }
                })
                .thenCompose(Function.identity());
    }

    /**
     * Logs the outcome and stores it. A status that cannot be stored is logged
     * here and rethrown, so the Message is rejected rather than acknowledged.
     * {@code attempt} is the number of Attempts of this Delivery: the retry
     * copies carry the earlier ones.
     *
     * @throws RecordingFailedException if the status cannot be stored
     */
    private void recordOutcome(Message message, int attempt, AttemptResult result) {
        UUID id = message.messageId();
        try (MessageIdScope ignored = MessageIdScope.of(id.toString())) {
            try {
                if (result.delivered()) {
                    store.markDelivered(id, attempt);
                    LOG.infof("Message delivered to Subscriber after %d Attempt(s)", attempt);
                } else {
                    LOG.errorf(result.failure(),
                            "Could not deliver Message to Subscriber after %d Attempt(s); recording it as FAILED and rejecting it to dead-letter queue",
                            attempt);
                    store.markFailed(id, attempt);
                }
            } catch (RecordingFailedException unrecorded) {
                LOG.errorf("Could not store Message status %s, rejecting it to dead-letter queue: %s",
                        result.delivered() ? "DELIVERED" : "FAILED", unrecorded.getMessage());
                throw unrecorded;
            }
        }
    }

    /** The {@code message_id} property if it is a UUID: anything else could be personal data. */
    private static Optional<UUID> publishedId(org.eclipse.microprofile.reactive.messaging.Message<?> incoming) {
        return incoming.getMetadata(IncomingRabbitMQMetadata.class)
                .flatMap(IncomingRabbitMQMetadata::getMessageId)
                .flatMap(MessageBody::uuid);
    }
}
