package br.com.lazarin.processor.infra;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.concurrent.CompletionStage;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

/**
 * The Subscriber's {@code POST /api/messages} (spec S8). Returns the raw
 * {@link Response} rather than throwing on error statuses, so
 * {@link SubscriberTransport} classifies every answer itself. Base URL:
 * {@code quarkus.rest-client.subscriber.url}.
 */
@RegisterRestClient(configKey = "subscriber")
@Path("/api/messages")
public interface SubscriberApi {

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    CompletionStage<Response> deliver(SubscriberBody body);
}
