package br.com.lazarin.processor.infra;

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
 * <p>A usable Message is logged as received and recorded, then delivered to
 * the Subscriber. Only a Delivered Message is acknowledged; an abandoned one is
 * recorded as Failed and rejected to the dead-letter queue (ADR-0001). An
 * unusable body, or a Message that cannot be recorded, is logged at ERROR and
 * rejected, which dead-letters it untouched.
 *
 * <p>Messages are handled as the prefetch allows, in no particular order. This
 * method only parses and records; Delivery, with its backoff, continues without
 * holding a worker thread, so a Message waiting to retry does not hold up the
 * others. Every step logs under its own {@link MessageIdScope}.
 */
@ApplicationScoped
public class MessageConsumer {

    private static final Logger LOG = Logger.getLogger(MessageConsumer.class);

    private final MessageStore store;
    private final SubscriberClient subscriber;

    MessageConsumer(MessageStore store, SubscriberClient subscriber) {
        this.store = store;
        this.subscriber = subscriber;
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
        try (MessageIdScope ignored = MessageIdScope.of(message.messageId().toString())) {
            CompletionStage<DeliveryOutcome> delivery;
            try {
                delivery = subscriber.deliver(message);
            } catch (RuntimeException unstarted) {
                // Delivery failed before any Attempt could be made: the status stays RECEIVED, and the Message is rejected to the dead-letter queue.
                LOG.errorf(unstarted, "Could not start Delivery to Subscriber; status stays RECEIVED, rejecting Message to dead-letter queue");
                return incoming.nack(unstarted);
            }
            return delivery.thenCompose(outcome -> settle(message, outcome, incoming));
        }
    }

    /**
     * Stores the outcome, then settles the broker message: acknowledged when
     * Delivered and stored, rejected to the dead-letter queue otherwise. The
     * MongoDB calls block, so they run on the worker pool, not on the thread
     * that received the Subscriber's last answer.
     */
    private CompletionStage<Void> settle(
            Message message,
            DeliveryOutcome outcome,
            org.eclipse.microprofile.reactive.messaging.Message<byte[]> incoming) {
        return CompletableFuture.runAsync(() -> recordOutcome(message, outcome), Infrastructure.getDefaultWorkerPool())
                .handle((ignored, failure) -> {
                    try (MessageIdScope ignoredScope = MessageIdScope.of(message.messageId().toString())) {
                        if (failure != null) {
                            // Rejected, not requeued (ADR-0001). The DLQ keeps it for a redrive, which may deliver it again: at-least-once allows that.
                            return incoming.nack(failure instanceof CompletionException && failure.getCause() != null
                                    ? failure.getCause()
                                    : failure);
                        }
                        return outcome.delivered() ? incoming.ack() : incoming.nack(outcome.failure());
                    }
                })
                .thenCompose(Function.identity());
    }

    /**
     * Logs the outcome and stores it. A status that cannot be stored is logged
     * here and rethrown, so the Message is rejected rather than acknowledged.
     *
     * @throws RecordingFailedException if the status cannot be stored
     */
    private void recordOutcome(Message message, DeliveryOutcome outcome) {
        UUID id = message.messageId();
        try (MessageIdScope ignored = MessageIdScope.of(id.toString())) {
            try {
                if (outcome.delivered()) {
                    store.markDelivered(id, outcome.attempts());
                    LOG.infof("Message delivered to Subscriber after %d Attempt(s)", outcome.attempts());
                } else {
                    LOG.errorf(outcome.failure(),
                            "Could not deliver Message to Subscriber after %d Attempt(s); recording it as FAILED and rejecting it to dead-letter queue",
                            outcome.attempts());
                    store.markFailed(id, outcome.attempts());
                }
            } catch (RecordingFailedException unrecorded) {
                LOG.errorf("Could not store Message status %s, rejecting it to dead-letter queue: %s",
                        outcome.delivered() ? "DELIVERED" : "FAILED", unrecorded.getMessage());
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
