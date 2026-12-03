package br.com.lazarin.subscriber.api;

import br.com.lazarin.subscriber.domain.InvalidMessageException;
import br.com.lazarin.subscriber.domain.Message;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;
import org.jboss.logging.MDC;

/**
 * Receives Deliveries from the Message Processor (spec S8).
 *
 * <p>{@code POST /api/messages} answers {@code 202} once the Message is
 * parsed. Unusable bodies answer {@code 400}; see {@link BadRequestMapper}.
 * Duplicates (same {@code messageId}) are accepted again.
 */
@Path("/api/messages")
public class MessageResource {

    private static final Logger LOG = Logger.getLogger(MessageResource.class);

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response receive(Message message) {
        if (message == null) {
            throw new InvalidMessageException("body is required");
        }
        MDC.put("messageId", message.messageId());
        try {
            LOG.info("Delivery received");
        } finally {
            MDC.remove("messageId");
        }
        return Response.accepted().build();
    }
}
