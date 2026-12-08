package br.com.lazarin.processor.api;

import br.com.lazarin.processor.domain.StatusUnavailableException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import org.jboss.logging.Logger;
import org.jboss.logging.MDC;

/**
 * The Processor's only exception-to-response mapping (spec S16).
 *
 * <p>Logs each failed status read once, with its {@code messageId} and cause,
 * because this is the boundary that answers it.
 */
// Not @ServerExceptionMapper: its build step loads the exception class in the Gradle daemon's
// JVM, which may be older than the Java 25 the class is compiled for.
@Provider
public class ErrorResponseMapper implements ExceptionMapper<StatusUnavailableException> {

    private static final Logger LOG = Logger.getLogger(ErrorResponseMapper.class);
    private static final String MDC_KEY = "messageId";

    /** The {@code 503} body. */
    record UnavailableResponse(String error) {
    }

    @Override
    public Response toResponse(StatusUnavailableException failure) {
        MDC.put(MDC_KEY, failure.messageId().toString());
        try {
            LOG.warn("Could not read Message status from MongoDB; answering 503, the query can be retried", failure);
        } finally {
            MDC.remove(MDC_KEY);
        }
        return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                .entity(new UnavailableResponse("store_unavailable"))
                .build();
    }
}
