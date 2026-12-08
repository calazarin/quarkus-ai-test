package br.com.lazarin.processor.infra;

import static br.com.lazarin.processor.infra.Bodies.MESSAGE_ID;
import static br.com.lazarin.processor.infra.Bodies.VALID;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;

import br.com.lazarin.processor.api.ErrorResponseMapper;
import br.com.lazarin.processor.domain.StatusUnavailableException;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.logging.Level;
import org.junit.jupiter.api.Test;

/**
 * Spec S16: {@code GET /api/messages/{messageId}} answers what the store holds.
 * Messages are written through {@link MessageStore}, the same path as the consumer.
 */
@QuarkusTest
class StatusQueryTest {

    private static final String RFC3339_MILLIS = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z";

    @Inject
    MessageStore store;

    // Fresh for every test, as in RecordingTest.
    private final String id = UUID.randomUUID().toString();
    private final String body = VALID.replace(MESSAGE_ID, id);

    private void recordReceived() {
        store.recordReceived(MessageBody.parse(body.getBytes(StandardCharsets.UTF_8)));
    }

    private ValidatableResponse status(String messageId) {
        return given().accept(ContentType.JSON)
                .get("/api/messages/{messageId}", messageId)
                .then();
    }

    @Test
    void aReceivedMessageHasNoDeliveredAt() {
        recordReceived();

        status(id).statusCode(200)
                .body("messageId", is(id))
                .body("status", is("RECEIVED"))
                .body("attempts", is(0))
                .body("submittedAt", is("2026-12-01T12:00:00.120Z"))
                .body("receivedAt", matchesPattern(RFC3339_MILLIS))
                .body("$", not(hasKey("deliveredAt")));
    }

    @Test
    void aDeliveredMessageCarriesItsDeliveryTime() {
        recordReceived();
        store.markDelivered(UUID.fromString(id), 2);

        status(id).statusCode(200)
                .body("status", is("DELIVERED"))
                .body("attempts", is(2))
                .body("deliveredAt", matchesPattern(RFC3339_MILLIS));
    }

    @Test
    void aFailedMessageHasNoDeliveredAt() {
        recordReceived();
        store.markFailed(UUID.fromString(id), 4);

        status(id).statusCode(200)
                .body("status", is("FAILED"))
                .body("attempts", is(4))
                .body("$", not(hasKey("deliveredAt")));
    }

    @Test
    void theBodyHasNoPhoneNumberAndNoText() {
        recordReceived();

        String text = status(id).statusCode(200).extract().asString();

        assertThat(text).doesNotContain("+5511", "+5521", "99999", "Olá", "Hello");
    }

    @Test
    void anUnknownMessageIsNotFound() {
        status(UUID.randomUUID().toString())
                .statusCode(404)
                .body("error", is("not_found"));
    }

    @Test
    void aPathThatIsNotAUuidIsNotFound() {
        // "1-1-1-1-1" is accepted by UUID.fromString but is not the canonical text of any UUID.
        status("not-a-uuid").statusCode(404);
        status("1-1-1-1-1").statusCode(404);
    }

    @Test
    void anUnavailableStoreAnswers503AndLogsTheQueryWithItsMessageId() {
        StatusUnavailableException failure = new StatusUnavailableException(
                UUID.fromString(id), new IllegalStateException("MongoDB did not answer"));

        try (CapturedLog log = new CapturedLog("br.com.lazarin.processor.api")) {
            Response response = new ErrorResponseMapper().toResponse(failure);

            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getEntity().toString()).contains("store_unavailable");
            assertThat(log.records()).singleElement().satisfies(record -> {
                assertThat(record.getLevel()).isEqualTo(Level.WARNING);
                assertThat(record.getMdc("messageId")).isEqualTo(id);
                assertThat(record.getThrown().getCause()).hasMessage("MongoDB did not answer");
            });
        }
    }
}
