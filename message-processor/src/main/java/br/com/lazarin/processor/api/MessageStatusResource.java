package br.com.lazarin.processor.api;

import br.com.lazarin.processor.domain.MessageRecord;
import br.com.lazarin.processor.domain.MessageStatus;
import br.com.lazarin.processor.infra.MessageStore;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Answers the status of a recorded Message (spec S16).
 *
 * <p>{@code GET /api/messages/{messageId}} answers {@code 200} with the record,
 * {@code 404} when no Message has that ID, and {@code 503} (see
 * {@link ErrorResponseMapper}) when MongoDB does not answer.
 */
@Path("/api/messages/{messageId}")
public class MessageStatusResource {

    private final MessageStore store;

    MessageStatusResource(MessageStore store) {
        this.store = store;
    }

    /** The {@code 200} body. Carries no phone number and no text. */
    record StatusResponse(
            UUID messageId,
            MessageStatus status,
            int attempts,
            Instant submittedAt,
            Instant receivedAt,
            @JsonInclude(JsonInclude.Include.NON_NULL) Instant deliveredAt) {

        static StatusResponse of(MessageRecord record) {
            return new StatusResponse(
                    record.messageId(),
                    record.status(),
                    record.attempts(),
                    record.submittedAt(),
                    record.receivedAt(),
                    record.deliveredAt());
        }
    }

    /** The {@code 404} body. */
    record NotFoundResponse(String error) {
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Response status(@PathParam("messageId") String messageId) {
        return parse(messageId)
                .flatMap(store::find)
                .<Response>map(record -> Response.ok(StatusResponse.of(record)).build())
                .orElseGet(() -> Response.status(Response.Status.NOT_FOUND)
                        .entity(new NotFoundResponse("not_found"))
                        .build());
    }

    // Only the canonical text names a Message: UUID.fromString also accepts shortened forms.
    private static Optional<UUID> parse(String text) {
        try {
            UUID id = UUID.fromString(text);
            return id.toString().equalsIgnoreCase(text) ? Optional.of(id) : Optional.empty();
        } catch (IllegalArgumentException notUuid) {
            return Optional.empty();
        }
    }
}
