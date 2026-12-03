package br.com.lazarin.subscriber.infra;

import br.com.lazarin.subscriber.domain.Message;
import br.com.lazarin.subscriber.domain.PhoneMask;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.cloudevents.CloudEvent;
import io.cloudevents.core.builder.CloudEventBuilder;
import io.cloudevents.jackson.JsonCloudEventData;
import io.cloudevents.jackson.JsonFormat;
import jakarta.enterprise.context.ApplicationScoped;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import org.jboss.logging.Logger;

/**
 * Records a received Message as a CloudEvent: one INFO log line whose message
 * is the CloudEvents 1.0 structured-mode JSON envelope (spec S9, ADR-0002).
 *
 * <p>Phones are masked everywhere in the envelope. The texts appear as they
 * are; this line is the only place where they are logged.
 */
@ApplicationScoped
public class CloudEventLogger {

    private static final Logger LOG = Logger.getLogger(CloudEventLogger.class);

    private static final URI SOURCE = URI.create("/message-processor");
    private static final String TYPE = "br.com.lazarin.message.received";
    private static final JsonFormat FORMAT = new JsonFormat();

    /** Logs {@code message} as received now. The caller owns the MDC. */
    public void log(Message message) {
        LOG.info(envelope(message, Instant.now()));
    }

    /** The log line for a Message received at {@code receivedAt}. */
    String envelope(Message message, Instant receivedAt) {
        CloudEvent event = CloudEventBuilder.v1()
                .withId(message.messageId())
                .withSource(SOURCE)
                .withType(TYPE)
                .withSubject(PhoneMask.mask(message.destination()))
                .withTime(receivedAt.atOffset(ZoneOffset.UTC))
                .withData("application/json", JsonCloudEventData.wrap(maskedData(message)))
                .build();
        return new String(FORMAT.serialize(event), StandardCharsets.UTF_8);
    }

    // Built field by field so that nothing reaches the log unless it is listed here.
    private static ObjectNode maskedData(Message message) {
        ObjectNode data = JsonNodeFactory.instance.objectNode()
                .put("messageId", message.messageId())
                .put("source", PhoneMask.mask(message.source()))
                .put("destination", PhoneMask.mask(message.destination()))
                .put("originalText", message.originalText());
        if (message.translatedText() != null) {
            data.put("translatedText", message.translatedText());
        }
        return data.put("submittedAt", message.submittedAt().toString());
    }
}
