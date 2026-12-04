package br.com.lazarin.bff.api;

import br.com.lazarin.bff.domain.FieldError;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import java.util.List;

/**
 * The BFF's only exception-to-response mapping (spec S4).
 *
 * <p>Every {@code 400} has the body {@code {"errors":[{"field","message"}]}};
 * every {@code 503} has {@code {"error":"broker_unavailable"}}. Other HTTP
 * failures keep the framework's response.
 */
// Not @ServerExceptionMapper: its build step loads the exception class in the Gradle daemon's
// JVM, which may be older than the Java 25 the class is compiled for.
@Provider
public class ErrorResponseMapper implements ExceptionMapper<FailedSubmissionException> {

    /** The {@code 400} body. */
    record ErrorResponse(List<FieldError> errors) {
    }

    /** The {@code 503} body. */
    record UnavailableResponse(String error) {
    }

    @Override
    public Response toResponse(FailedSubmissionException failure) {
        return switch (failure) {
            case RejectedSubmissionException rejected -> Response.status(Response.Status.BAD_REQUEST)
                    .entity(new ErrorResponse(rejected.errors()))
                    .build();
            case UnavailableBrokerException _ -> Response.status(Response.Status.SERVICE_UNAVAILABLE)
                    .entity(new UnavailableResponse("broker_unavailable"))
                    .build();
        };
    }
}
