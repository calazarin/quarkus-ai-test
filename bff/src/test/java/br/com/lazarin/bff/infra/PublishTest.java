package br.com.lazarin.bff.infra;

import static br.com.lazarin.bff.Submissions.VALID;
import static br.com.lazarin.bff.Submissions.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.GetResponse;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Specs S4 and S5: an accepted Submission is on the broker, confirmed, before the {@code 202}. */
@QuarkusTest
class PublishTest {

    private static final String QUEUE = "message-processor.messages";
    private static final String DEAD_LETTERS = "messages.dlq";

    private Broker broker;

    @BeforeEach
    void emptyQueues() throws IOException, TimeoutException {
        broker = new Broker();
        broker.channel.queuePurge(QUEUE);
        broker.channel.queuePurge(DEAD_LETTERS);
    }

    @AfterEach
    void disconnect() throws IOException, TimeoutException {
        broker.close();
    }

    private static String submit(String body) {
        return post(body).statusCode(202).extract().path("messageId");
    }

    private static JsonNode json(GetResponse response) throws IOException {
        return new ObjectMapper().readTree(response.getBody());
    }

    @Test
    void publishesTheNormalizedMessage() throws Exception {
        String messageId = submit(VALID.replace("Olá", " Olá "));

        GetResponse published = broker.take(QUEUE);

        assertThat(published.getEnvelope().getExchange()).isEqualTo("messages");
        assertThat(published.getEnvelope().getRoutingKey()).isEqualTo("message.submitted");
        assertThat(published.getProps().getContentType()).isEqualTo("application/json");
        assertThat(published.getProps().getDeliveryMode()).isEqualTo(2);
        assertThat(published.getProps().getMessageId()).isEqualTo(messageId);
        JsonNode body = json(published);
        assertThat(body.properties()).extracting(Map.Entry::getKey).containsExactlyInAnyOrder(
                "messageId", "source", "destination", "originalText", "translatedText", "submittedAt");
        assertThat(body.get("messageId").asText()).isEqualTo(messageId);
        assertThat(body.get("source").asText()).isEqualTo("+5511999998888");
        assertThat(body.get("destination").asText()).isEqualTo("+5521988887777");
        assertThat(body.get("originalText").asText()).isEqualTo("Olá");
        assertThat(body.get("translatedText").asText()).isEqualTo("Hello");
        assertThat(Instant.parse(body.get("submittedAt").asText())).isBeforeOrEqualTo(Instant.now());
    }

    @Test
    void omitsAbsentTranslatedText() throws Exception {
        submit(VALID.replace("Hello", "  "));

        assertThat(json(broker.take(QUEUE)).has("translatedText")).isFalse();
    }

    @Test
    void publishesNothingForARejectedSubmission() throws Exception {
        post("{}").statusCode(400);
        String accepted = submit(VALID);

        assertThat(broker.take(QUEUE).getProps().getMessageId()).isEqualTo(accepted);
    }

    @Test
    void deadLettersWhatTheQueueRejects() throws Exception {
        String messageId = submit(VALID);

        broker.channel.basicReject(broker.take(QUEUE).getEnvelope().getDeliveryTag(), false);

        assertThat(broker.take(DEAD_LETTERS).getProps().getMessageId()).isEqualTo(messageId);
    }

    @Test
    void answers503WhenTheBrokerNacks() throws Exception {
        // A full queue that refuses publishes makes the broker nack them.
        String full = broker.channel.queueDeclare("", false, true, true,
                Map.of("x-max-length", 0, "x-overflow", "reject-publish")).getQueue();
        broker.channel.queueBind(full, "messages", "message.submitted");
        try {
            post(VALID).statusCode(503).contentType(ContentType.JSON).body("error", is("broker_unavailable"));
        } finally {
            broker.channel.queueDelete(full);
        }
        submit(VALID);
    }
}
