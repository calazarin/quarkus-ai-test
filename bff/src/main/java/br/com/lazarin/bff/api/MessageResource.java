package br.com.lazarin.bff.api;

import br.com.lazarin.bff.domain.Message;
import br.com.lazarin.bff.domain.PhoneNumber;
import br.com.lazarin.bff.infra.MessagePublisher;
import br.com.lazarin.bff.infra.UnconfirmedPublishException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.time.Clock;
import java.util.UUID;
import org.jboss.logging.Logger;
import org.jboss.logging.MDC;
import org.jboss.resteasy.reactive.ResponseStatus;

/**
 * Receives Submissions (spec S4).
 *
 * <p>{@code POST /api/messages} answers {@code 202} with the new Message ID
 * once a Message satisfying specs S2 and S3 is confirmed by the broker. Invalid
 * input answers {@code 400} and an unconfirmed publish {@code 503}; see
 * {@link ErrorResponseMapper}.
 *
 * <p>While the Message of an accepted input is being published, every log line
 * of the request carries its {@code messageId} in the MDC (spec S11).
 */
@Path("/api/messages")
public class MessageResource {

    private static final Logger LOG = Logger.getLogger(MessageResource.class);
    private static final String MDC_KEY = "messageId";
    private static final Clock CLOCK = Clock.systemUTC();

    private final MessagePublisher publisher;

    MessageResource(MessagePublisher publisher) {
        this.publisher = publisher;
    }

    /** The {@code 202} body. */
    record SubmissionResponse(UUID messageId) {
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ResponseStatus(202)
    public SubmissionResponse submit(SubmissionRequest request) {
        Message.Submission submission = Message.submit(
                CLOCK,
                request.source(),
                request.destination(),
                request.originalText(),
                request.translatedText());
        return switch (submission) {
            case Message.Submission.Accepted accepted -> published(accepted.message());
            case Message.Submission.Rejected rejected -> throw new RejectedSubmissionException(rejected.errors());
        };
    }

    private SubmissionResponse published(Message message) {
        MDC.put(MDC_KEY, message.messageId().toString());
        try {
            publisher.publish(message);
            LOG.infof("Submission accepted: source=%s destination=%s",
                    PhoneNumber.mask(message.source()), PhoneNumber.mask(message.destination()));
            return new SubmissionResponse(message.messageId());
        } catch (UnconfirmedPublishException unconfirmed) {
            // Already logged with its cause by MessagePublisher; the 503 is the outcome.
            throw new UnavailableBrokerException(unconfirmed);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }
}
