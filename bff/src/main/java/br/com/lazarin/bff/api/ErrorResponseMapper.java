package br.com.lazarin.bff.api;

import br.com.lazarin.bff.domain.FieldError;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import java.util.List;

/**
 * The BFF's only exception-to-response mapping (spec S4).
 *
 * <p>Every {@code 400} has the body {@code {"errors":[{"field","message"}]}}.
 * Other HTTP failures keep the framework's response.
 */
// Not @ServerExceptionMapper: its build step loads the exception class in the Gradle daemon's
// JVM, which may be older than the Java 25 the class is compiled for.
@Provider
public class ErrorResponseMapper implements ExceptionMapper<RejectedSubmissionException> {

    /** The {@code 400} body. */
    record ErrorResponse(List<FieldError> errors) {
    }

    @Override
    public Response toResponse(RejectedSubmissionException failure) {
        return Response.status(Response.Status.BAD_REQUEST)
                .entity(new ErrorResponse(failure.errors()))
                .build();
    }
}
