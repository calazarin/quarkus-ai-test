package br.com.lazarin.bff.api;

import br.com.lazarin.bff.domain.FieldError;
import br.com.lazarin.bff.domain.Message;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.jboss.resteasy.reactive.ResponseStatus;

/**
 * Receives Submissions (spec S4).
 *
 * <p>{@code POST /api/messages} answers {@code 202} with the new Message ID
 * when the input satisfies specs S2 and S3, and {@code 400} otherwise; see
 * {@link ErrorResponseMapper}.
 */
@Path("/api/messages")
public class MessageResource {

    private static final Clock CLOCK = Clock.systemUTC();

    /** The {@code 202} body. */
    record SubmissionResponse(UUID messageId) {
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ResponseStatus(202)
    public SubmissionResponse submit(SubmissionRequest request) {
        if (request == null) {
            throw new RejectedSubmissionException(List.of(new FieldError("body", "is required")));
        }
        Message.Submission submission = Message.submit(
                CLOCK,
                request.source(),
                request.destination(),
                request.originalText(),
                request.translatedText());
        return switch (submission) {
            case Message.Submission.Accepted accepted -> new SubmissionResponse(accepted.message().messageId());
            case Message.Submission.Rejected rejected -> throw new RejectedSubmissionException(rejected.errors());
        };
    }
}
