package br.com.lazarin.subscriber.api;

import br.com.lazarin.subscriber.domain.InvalidMessageException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * The single place that turns an unusable request body into {@code 400}.
 *
 * <p>Handles a missing body ({@link InvalidMessageException} thrown by
 * {@link DeliveryReceipt}). Malformed JSON, wrongly typed fields and missing required
 * fields (Jackson wraps the exception from {@code Message}'s constructor)
 * are answered with {@code 400} by Quarkus REST's Jackson integration;
 * {@code MessageResourceTest} pins that behavior.
 */
@Provider
public class BadRequestMapper implements ExceptionMapper<InvalidMessageException> {

    @Override
    public Response toResponse(InvalidMessageException failure) {
        return Response.status(Response.Status.BAD_REQUEST).build();
    }
}
