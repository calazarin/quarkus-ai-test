package br.com.lazarin.processor.infra;

import br.com.lazarin.processor.domain.InvalidMessageException;
import br.com.lazarin.processor.domain.Message;
import io.smallrye.reactive.messaging.annotations.Blocking;
import io.smallrye.reactive.messaging.rabbitmq.IncomingRabbitMQMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;
import org.jboss.logging.MDC;

/**
 * Takes Messages off the broker (spec S6). Queue, topology, prefetch and
 * connection are configuration of the incoming channel.
 *
 * <p>A usable Message is logged as received, recorded, and only then
 * acknowledged; nothing delivers it yet. An unusable body, or a Message that
 * cannot be recorded, is logged at ERROR and rejected, which dead-letters it
 * untouched.
 *
 * <p>Messages are handled on worker threads, several at a time and in no
 * particular order, as many as the prefetch allows.
 */
@ApplicationScoped
public class MessageConsumer {

    private static final Logger LOG = Logger.getLogger(MessageConsumer.class);
    private static final String MDC_KEY = "messageId";

    private final MessageStore store;

    MessageConsumer(MessageStore store) {
        this.store = store;
    }

    @Incoming("messages-in")
    @Blocking(ordered = false)
    CompletionStage<Void> consume(org.eclipse.microprofile.reactive.messaging.Message<byte[]> incoming) {
        try {
            Message message = MessageBody.parse(incoming.getPayload());
            MDC.put(MDC_KEY, message.messageId().toString());
            LOG.info("Message received");
            store.recordReceived(message);
            return incoming.ack();
        } catch (RecordingFailedException unrecorded) {
            // No cause is attached: RecordingFailedException keeps the driver's cause out of the logs on purpose (spec S7, S11).
            LOG.errorf("Message not recorded, rejected to dead-letter queue: %s", unrecorded.getMessage());
            return incoming.nack(unrecorded);
        } catch (InvalidMessageException unusable) {
            // The body cannot be trusted for an id; the AMQP property (spec S5) still can name the Message.
            publishedId(incoming).ifPresent(id -> MDC.put(MDC_KEY, id.toString()));
            LOG.errorf("Message rejected to dead-letter queue: %s", unusable.getMessage());
            // Rejected while the MDC is set: the connector logs a line of its own here.
            return incoming.nack(unusable);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    /** The {@code message_id} property if it is a UUID: anything else could be personal data. */
    private static Optional<UUID> publishedId(org.eclipse.microprofile.reactive.messaging.Message<?> incoming) {
        return incoming.getMetadata(IncomingRabbitMQMetadata.class)
                .flatMap(IncomingRabbitMQMetadata::getMessageId)
                .flatMap(MessageBody::uuid);
    }
}
