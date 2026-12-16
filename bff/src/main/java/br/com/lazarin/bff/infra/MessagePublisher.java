package br.com.lazarin.bff.infra;

import br.com.lazarin.bff.domain.Message;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.quarkus.runtime.annotations.RegisterForReflection;
import io.smallrye.reactive.messaging.MutinyEmitter;
import io.smallrye.reactive.messaging.rabbitmq.OutgoingRabbitMQMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Metadata;
import org.jboss.logging.Logger;

/**
 * Puts Messages on the broker, in the wire form of spec S5. Exchange, routing
 * key and connection are configuration of the outgoing channel.
 */
@ApplicationScoped
public class MessagePublisher {

    private static final Logger LOG = Logger.getLogger(MessagePublisher.class);
    private static final int PERSISTENT = 2;

    private final MutinyEmitter<Body> emitter;
    private final Duration confirmTimeout;

    MessagePublisher(
            @Channel("messages-out") MutinyEmitter<Body> emitter,
            @ConfigProperty(name = "bff.publish.confirm-timeout") Duration confirmTimeout) {
        this.emitter = emitter;
        this.confirmTimeout = confirmTimeout;
    }

    /**
     * Publishes a Message and blocks until the broker confirms it, at most
     * {@code bff.publish.confirm-timeout}. Must not run on an I/O thread.
     * Logs the outcome, with the cause of a failure (spec S11).
     *
     * @throws UnconfirmedPublishException if no confirm arrived: broker
     *         unreachable, publish nacked or timed out. The broker may still
     *         receive the Message later.
     */
    public void publish(Message message) {
        OutgoingRabbitMQMetadata properties = new OutgoingRabbitMQMetadata.Builder()
                .withContentType("application/json")
                .withDeliveryMode(PERSISTENT)
                .withMessageId(message.messageId().toString())
                .build();
        try {
            emitter.sendMessage(org.eclipse.microprofile.reactive.messaging.Message.of(
                            Body.of(message), Metadata.of(properties)))
                    .await().atMost(confirmTimeout);
        } catch (RuntimeException failure) {
            // Also thrown at once when unconfirmed publishes have filled the emitter's buffer.
            // The cause is what tells a broker outage from a defect.
            LOG.warnf(failure, "Publish failed: no broker confirm (timeout %d ms or emitter buffer full)", confirmTimeout.toMillis());
            throw new UnconfirmedPublishException(failure);
        }
        LOG.info("Publish confirmed");
    }

    /** The S1 field names and formats, independent of how the domain type evolves or Jackson is set up. */
    // Serialized by Jackson, which the native image cannot see without this: the body would be {}.
    @RegisterForReflection
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Body(
            UUID messageId,
            String source,
            String destination,
            String originalText,
            String translatedText,
            String submittedAt) {

        static Body of(Message message) {
            return new Body(
                    message.messageId(),
                    message.source(),
                    message.destination(),
                    message.originalText(),
                    message.translatedText(),
                    message.submittedAt().toString());
        }

        /** Redacted: the default record form would print raw phones and texts. */
        @Override
        public String toString() {
            return "Body[messageId=" + messageId + "]";
        }
    }
}
