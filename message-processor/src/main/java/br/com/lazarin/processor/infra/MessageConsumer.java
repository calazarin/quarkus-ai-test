package br.com.lazarin.processor.infra;

import br.com.lazarin.processor.domain.InvalidMessageException;
import br.com.lazarin.processor.domain.Message;
import io.smallrye.reactive.messaging.rabbitmq.IncomingRabbitMQMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;
import org.jboss.logging.MDC;

/**
 * Takes Messages off the broker (spec S6). Queue, topology, prefetch and
 * connection are configuration of the incoming channel.
 *
 * <p>An unusable body is logged at ERROR and rejected, which dead-letters it
 * untouched. A usable Message is logged as received and acknowledged; nothing
 * records or delivers it yet.
 */
@ApplicationScoped
public class MessageConsumer {

    private static final Logger LOG = Logger.getLogger(MessageConsumer.class);
    private static final String MDC_KEY = "messageId";

    @Incoming("messages-in")
    CompletionStage<Void> consume(org.eclipse.microprofile.reactive.messaging.Message<byte[]> incoming) {
        Message message;
        try {
            message = MessageBody.parse(incoming.getPayload());
        } catch (InvalidMessageException unusable) {
            // The body cannot be trusted for an id; the AMQP property (spec S5) still can name the Message.
            withMessageId(publishedId(incoming), () -> LOG.errorf("Message rejected: %s", unusable.getMessage()));
            return incoming.nack(unusable);
        }
        withMessageId(message.messageId(), () -> LOG.info("Message received"));
        return incoming.ack();
    }

    /** The {@code message_id} property if it is a UUID: anything else could be personal data. */
    private static UUID publishedId(org.eclipse.microprofile.reactive.messaging.Message<?> incoming) {
        return incoming.getMetadata(IncomingRabbitMQMetadata.class)
                .flatMap(IncomingRabbitMQMetadata::getMessageId)
                .flatMap(MessageBody::uuid)
                .orElse(null);
    }

    private static void withMessageId(UUID messageId, Runnable logging) {
        if (messageId != null) {
            MDC.put(MDC_KEY, messageId.toString());
        }
        try {
            logging.run();
        } finally {
            MDC.remove(MDC_KEY);
        }
    }
}
