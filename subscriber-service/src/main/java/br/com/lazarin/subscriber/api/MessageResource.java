package br.com.lazarin.subscriber.api;

import br.com.lazarin.subscriber.domain.Message;
import br.com.lazarin.subscriber.infra.CloudEventLogger;
import br.com.lazarin.subscriber.infra.FailureInjectable;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Receives Deliveries from the Message Processor (spec S8).
 *
 * <p>{@code POST /api/messages} answers {@code 202} once the Message is
 * parsed and recorded as a CloudEvent ({@link CloudEventLogger}). Unusable
 * bodies answer {@code 400}; see {@link BadRequestMapper}. Duplicates (same
 * {@code messageId}) are accepted again. Configured failures can replace or
 * delay the answer; see {@link FailureInjectable}.
 */
@Path("/api/messages")
public class MessageResource {

    private final CloudEventLogger cloudEvents;

    MessageResource(CloudEventLogger cloudEvents) {
        this.cloudEvents = cloudEvents;
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @FailureInjectable
    public Response receive(Message message) {
        cloudEvents.log(message);
        return Response.accepted().build();
    }
}
