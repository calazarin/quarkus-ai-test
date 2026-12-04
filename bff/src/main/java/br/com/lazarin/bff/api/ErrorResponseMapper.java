package br.com.lazarin.bff.api;

import br.com.lazarin.bff.domain.FieldError;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import java.util.List;
import java.util.stream.Collectors;
import org.jboss.logging.Logger;

/**
 * The BFF's only exception-to-response mapping (spec S4).
 *
 * <p>Every {@code 400} has the body {@code {"errors":[{"field","message"}]}};
 * every {@code 503} has {@code {"error":"broker_unavailable"}}. Other HTTP
 * failures keep the framework's response.
 *
 * <p>Also logs every rejected Submission (spec S11), naming the invalid fields
 * and never what was typed. A rejected Submission has no Message ID.
 */
// Not @ServerExceptionMapper: its build step loads the exception class in the Gradle daemon's
// JVM, which may be older than the Java 25 the class is compiled for.
@Provider
public class ErrorResponseMapper implements ExceptionMapper<FailedSubmissionException> {

    private static final Logger LOG = Logger.getLogger(ErrorResponseMapper.class);

    /** The {@code 400} body. */
    record ErrorResponse(List<FieldError> errors) {
    }

    /** The {@code 503} body. */
    record UnavailableResponse(String error) {
    }

    @Override
    public Response toResponse(FailedSubmissionException failure) {
        return switch (failure) {
            case RejectedSubmissionException rejected -> rejection(rejected.errors());
            case UnavailableBrokerException _ -> Response.status(Response.Status.SERVICE_UNAVAILABLE)
                    .entity(new UnavailableResponse("broker_unavailable"))
                    .build();
        };
    }

    private static Response rejection(List<FieldError> errors) {
        LOG.infof("Submission rejected: invalid %s",
                errors.stream().map(FieldError::field).collect(Collectors.joining(", ")));
        return Response.status(Response.Status.BAD_REQUEST)
                .entity(new ErrorResponse(errors))
                .build();
    }
}
