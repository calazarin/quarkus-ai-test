package br.com.lazarin.bff.api;

import br.com.lazarin.bff.domain.FieldError;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.util.List;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/**
 * The BFF's only exception-to-response mapping (spec S4).
 *
 * <p>Every {@code 400} has the body {@code {"errors":[{"field","message"}]}}.
 * A body that cannot be read as a Submission (malformed JSON, no object, a
 * field holding an object or array) is reported as the single field
 * {@code body}. Other HTTP failures keep the framework's response.
 */
public class ErrorResponseMapper {

    /** The {@code 400} body. */
    record ErrorResponse(List<FieldError> errors) {
    }

    @ServerExceptionMapper
    Response rejectedSubmission(RejectedSubmissionException failure) {
        return badRequest(failure.errors());
    }

    /** Well-formed JSON of the wrong shape. */
    @ServerExceptionMapper
    Response wrongShape(MismatchedInputException failure) {
        return unreadableBody();
    }

    /** Quarkus REST wraps JSON syntax errors in a {@code WebApplicationException}. */
    @ServerExceptionMapper
    Response httpFailure(WebApplicationException failure) {
        return failure.getCause() instanceof JsonProcessingException
                ? unreadableBody()
                : failure.getResponse();
    }

    private static Response unreadableBody() {
        return badRequest(List.of(new FieldError("body", "must be a JSON object with text fields")));
    }

    private static Response badRequest(List<FieldError> errors) {
        return Response.status(Response.Status.BAD_REQUEST)
                .entity(new ErrorResponse(errors))
                .build();
    }
}
