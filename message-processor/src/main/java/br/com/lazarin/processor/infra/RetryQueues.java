package br.com.lazarin.processor.infra;

import io.smallrye.reactive.messaging.rabbitmq.IncomingRabbitMQMetadata;
import io.smallrye.reactive.messaging.rabbitmq.OutgoingRabbitMQMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Emitter;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.Metadata;

/**
 * Republishes a Message between Attempts (spec S6, ADR-0005). The copy goes to
 * the retry exchange, whose queue holds it for the delay (see
 * {@link RetryTopology}), so nothing in the Processor waits. The copy carries
 * the Attempts made so far in the {@link #ATTEMPTS_HEADER} header, so a copy
 * that comes back continues the count. The Message stays RECEIVED until its last
 * Attempt.
 */
@ApplicationScoped
final class RetryQueues {

    /** The header counting the Attempts a copy of a Message has already had. */
    static final String ATTEMPTS_HEADER = "x-attempts";

    private static final int PERSISTENT = 2;

    private final Emitter<byte[]> republish;
    private final RetrySchedule schedule;

    RetryQueues(@Channel("messages-retry") Emitter<byte[]> republish, RetrySchedule schedule) {
        this.republish = republish;
        this.schedule = schedule;
    }

    /**
     * Publishes the Message's body as the copy that follows Attempt
     * {@code attempt}. The stage completes when the broker confirms the copy, so
     * the caller may acknowledge the Message it came from only then.
     *
     * @return a stage that fails if the broker does not confirm the copy
     */
    CompletionStage<Void> schedule(byte[] body, UUID messageId, int attempt) {
        OutgoingRabbitMQMetadata metadata = new OutgoingRabbitMQMetadata.Builder()
                .withRoutingKey(schedule.queueAfter(attempt))
                .withHeader(ATTEMPTS_HEADER, attempt)
                .withMessageId(messageId.toString())
                .withContentType("application/json")
                .withDeliveryMode(PERSISTENT)
                .withExpiration(Long.toString(schedule.delayMillisAfter(attempt)))
                .build();
        CompletableFuture<Void> confirmed = new CompletableFuture<>();
        // Emitter.send(Message) returns nothing: the outcome arrives through the message's own ack and nack callbacks.
        republish.send(Message.of(body, Metadata.of(metadata))
                .withAck(() -> {
                    confirmed.complete(null);
                    return CompletableFuture.completedFuture(null);
                })
                .withNack(failure -> {
                    confirmed.completeExceptionally(failure);
                    return CompletableFuture.completedFuture(null);
                }));
        return confirmed;
    }

    /**
     * The Attempts already made for the Message this copy carries: 0 for a
     * Message that comes from its submission or from a redrive (the redrive
     * script drops this header).
     */
    static int attemptsBefore(Message<?> incoming) {
        return incoming.getMetadata(IncomingRabbitMQMetadata.class)
                .flatMap(metadata -> metadata.getHeader(ATTEMPTS_HEADER, Number.class))
                .map(Number::intValue)
                .orElse(0);
    }
}
