package br.com.lazarin.bff.api;

import br.com.lazarin.bff.domain.FieldError;
import jakarta.ws.rs.core.Response;
import java.util.List;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/**
 * The BFF's only exception-to-response mapping (spec S4).
 *
 * <p>Every {@code 400} has the body {@code {"errors":[{"field","message"}]}}.
 * Other HTTP failures keep the framework's response.
 */
public class ErrorResponseMapper {

    /** The {@code 400} body. */
    record ErrorResponse(List<FieldError> errors) {
    }

    @ServerExceptionMapper
    Response rejectedSubmission(RejectedSubmissionException failure) {
        return Response.status(Response.Status.BAD_REQUEST)
                .entity(new ErrorResponse(failure.errors()))
                .build();
    }
}
