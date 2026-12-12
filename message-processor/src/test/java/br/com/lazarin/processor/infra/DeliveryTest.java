package br.com.lazarin.processor.infra;

import static br.com.lazarin.processor.infra.Bodies.MESSAGE_ID;
import static br.com.lazarin.processor.infra.Bodies.VALID;
import static br.com.lazarin.processor.infra.Broker.DEAD_LETTERS;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import org.bson.Document;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Spec S6 step 3 to 5: Delivery to the Subscriber, its retries, and how the
 * outcome is recorded and the broker message settled. The Subscriber is the
 * WireMock Dev Service; each test stubs its own Message ID, so tests do not
 * answer for each other's Messages.
 */
@QuarkusTest
@ConnectWireMock
class DeliveryTest {

    private static final String PATH = "/api/messages";
    private static final String QUEUE = "message-processor.messages";
    private static final String DELIVERED = "DELIVERED";
    private static final String FAILED = "FAILED";

    @Inject
    MongoClient mongo;

    WireMock wiremock;

    private MongoDatabase database;
    private MongoCollection<Document> messages;
    private Broker broker;
    // Fresh for every test: Messages other tests published may still be in flight.
    private final String id = UUID.randomUUID().toString();
    private final String body = VALID.replace(MESSAGE_ID, id);

    @BeforeEach
    void connect() throws IOException, TimeoutException {
        database = mongo.getDatabase("message_delivery");
        messages = database.getCollection("messages");
        broker = new Broker();
        broker.channel.queuePurge(DEAD_LETTERS);
    }

    @AfterEach
    void disconnect() throws IOException, TimeoutException {
        broker.close();
    }

    @Test
    void deliversTheMessageAndAcknowledgesIt() throws Exception {
        subscriberAnswers(aResponse().withStatus(202));

        broker.publish("messages", id, body);

        awaitStatus(DELIVERED);
        assertThat(find(id).getInteger("attempts")).isEqualTo(1);
        assertThat(find(id).getDate("deliveredAt")).isNotNull();
        awaitAcknowledged();
        assertThat(broker.channel.messageCount(DEAD_LETTERS)).isZero();
    }

    @Test
    void sendsTheMessageInTheWireFormatOfSpecS8() throws Exception {
        subscriberAnswers(aResponse().withStatus(202));

        broker.publish("messages", id, body);
        awaitStatus(DELIVERED);

        WireMock.verify(postRequestedFor(urlEqualTo(PATH)).withRequestBody(equalToJson("""
                {"messageId":"%s","source":"+5511999998888","destination":"+5521988887777",
                 "originalText":"Olá","translatedText":"Hello","submittedAt":"2026-12-01T12:00:00.120Z"}"""
                .formatted(id), true, false)));
    }

    @Test
    void omitsAnAbsentTranslatedTextFromTheBody() throws Exception {
        subscriberAnswers(aResponse().withStatus(202));

        broker.publish("messages", id, body.replace("\"Hello\"", "\"  \""));
        awaitStatus(DELIVERED);

        String sent = wiremock.find(postRequestedFor(urlEqualTo(PATH)).withRequestBody(containing(id)))
                .get(0).getBodyAsString();
        assertThat(sent).doesNotContain("translatedText");
    }

    @Test
    void retriesServerErrorsThenAbandonsTheDelivery() throws Exception {
        subscriberAnswers(aResponse().withStatus(503));

        long started = System.nanoTime();
        broker.publish("messages", id, body);

        // Three retries, each waiting in a retry queue for about 1, 2 and 4 seconds (ADR-0005).
        awaitStatus(FAILED, Duration.ofSeconds(20));
        // The retry queues hold each copy for at least its base delay, so the waits add up to at least 7 seconds.
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isGreaterThanOrEqualTo(Duration.ofMillis(7000));
        assertThat(find(id).getInteger("attempts")).isEqualTo(4);
        assertThat(broker.take(DEAD_LETTERS).getBody()).isEqualTo(body.getBytes(StandardCharsets.UTF_8));
        assertThat(requestsFor(id)).isEqualTo(4);
    }

    @Test
    void abandonsAClientErrorWithoutRetrying() throws Exception {
        subscriberAnswers(aResponse().withStatus(400));

        broker.publish("messages", id, body);

        awaitStatus(FAILED);
        assertThat(find(id).getInteger("attempts")).isEqualTo(1);
        assertThat(broker.take(DEAD_LETTERS).getBody()).isNotEmpty();
        assertThat(requestsFor(id)).isEqualTo(1);
    }

    @Test
    void retriesATimeoutAndDeliversOnTheNextAttempt() throws Exception {
        // First Attempt answers after 3 seconds, past the 2 second timeout; the second one is accepted at once.
        wiremock.register(post(urlEqualTo(PATH)).withRequestBody(containing(id)).atPriority(1)
                .inScenario("slow " + id)
                .whenScenarioStateIs(Scenario.STARTED)
                .willSetStateTo("answered")
                .willReturn(aResponse().withStatus(202).withFixedDelay(3000)));
        wiremock.register(post(urlEqualTo(PATH)).withRequestBody(containing(id)).atPriority(1)
                .inScenario("slow " + id)
                .whenScenarioStateIs("answered")
                .willReturn(aResponse().withStatus(202)));

        broker.publish("messages", id, body);

        awaitStatus(DELIVERED);
        assertThat(find(id).getInteger("attempts")).isEqualTo(2);
    }

    @Test
    void logsEachAttemptWithItsOutcomeUnderTheMessageId() throws Exception {
        wiremock.register(post(urlEqualTo(PATH)).withRequestBody(containing(id)).atPriority(1)
                .inScenario("refused " + id)
                .whenScenarioStateIs(Scenario.STARTED)
                .willSetStateTo("accepted")
                .willReturn(aResponse().withStatus(503)));
        wiremock.register(post(urlEqualTo(PATH)).withRequestBody(containing(id)).atPriority(1)
                .inScenario("refused " + id)
                .whenScenarioStateIs("accepted")
                .willReturn(aResponse().withStatus(202)));
        try (CapturedLog log = new CapturedLog("br.com.lazarin.processor")) {
            broker.publish("messages", id, body);
            Await.until("the outcome line for " + id, () -> ownLines(log).stream()
                    .anyMatch(record -> record.getFormattedMessage().startsWith("Message delivered")));

            assertThat(ownLines(log)).anySatisfy(record -> {
                assertThat(record.getLevel()).isEqualTo(Level.WARNING);
                assertThat(record.getFormattedMessage()).startsWith("Could not deliver Message to Subscriber (Attempt 1 of 4")
                        .contains("scheduling retry");
            });
            assertThat(ownLines(log)).anySatisfy(record -> {
                assertThat(record.getLevel()).isEqualTo(Level.INFO);
                assertThat(record.getFormattedMessage()).isEqualTo("Attempt 2 of 4: Subscriber accepted Message (HTTP 202)");
            });
            assertThat(ownLines(log)).anySatisfy(record ->
                    assertThat(record.getFormattedMessage()).isEqualTo("Message delivered to Subscriber after 2 Attempt(s)"));
            log.assertNeverShows("+5511999998888", "+5521988887777", "Olá");
        }
    }

    @Test
    void logsAnAbandonedDeliveryOnceAtErrorWithTheMessageId() throws Exception {
        subscriberAnswers(aResponse().withStatus(400));
        try (CapturedLog log = new CapturedLog("br.com.lazarin.processor")) {
            broker.publish("messages", id, body);
            awaitStatus(FAILED);
            Await.until("the ERROR line for " + id, () -> ownLines(log).stream()
                    .anyMatch(record -> record.getLevel().equals(Level.SEVERE)));

            assertThat(ownLines(log)).filteredOn(record -> record.getLevel().equals(Level.SEVERE)).singleElement()
                    .satisfies(record -> assertThat(record.getFormattedMessage())
                            .startsWith("Could not deliver Message to Subscriber after 1 Attempt(s)"));
            log.assertNeverShows("+5511999998888", "+5521988887777", "Olá");
        }
    }

    @Test
    void acceptsEveryCopyOfAMessageAndRecordsOneDocument() throws Exception {
        subscriberAnswers(aResponse().withStatus(202));

        broker.publish("messages", id, body);
        broker.publish("messages", id, body);

        awaitStatus(DELIVERED);
        awaitAcknowledged();
        assertThat(messages.countDocuments(Filters.eq("_id", id))).isEqualTo(1);
        assertThat(broker.channel.messageCount(DEAD_LETTERS)).isZero();
    }

    @Test
    void deadLettersADeliveredMessageWhoseStatusCannotBeStoredWithoutLoggingItsContent() throws Exception {
        subscriberAnswers(aResponse().withStatus(202));
        // Refuses the update to DELIVERED; RECEIVED, the insert, is still accepted.
        refuseWrites(new Document("status", new Document("$ne", DELIVERED)));
        try (CapturedLog log = new CapturedLog(MessageConsumer.class.getName())) {
            broker.publish("messages", id, body);
            broker.take(DEAD_LETTERS);

            assertThat(log.errors()).singleElement().satisfies(record -> {
                assertThat(record.getMdc("messageId")).isEqualTo(id);
                assertThat(record.getFormattedMessage()).startsWith("Could not store Message status DELIVERED");
            });
            log.assertNeverShows("99999", "Olá");
            assertThat(find(id).getString("status")).isEqualTo("RECEIVED");
        } finally {
            refuseWrites(new Document());
        }
    }

    /** The records this test's Message put in the MDC, whatever logger published them. */
    private List<ExtLogRecord> ownLines(CapturedLog log) {
        return log.records().stream().filter(record -> id.equals(record.getMdc("messageId"))).toList();
    }

    /** Answers this test's Message with the given response, ahead of the accept-all stub. */
    private void subscriberAnswers(ResponseDefinitionBuilder response) {
        wiremock.register(post(urlEqualTo(PATH)).withRequestBody(containing(id)).atPriority(1).willReturn(response));
    }

    private int requestsFor(String messageId) {
        return wiremock.find(postRequestedFor(urlEqualTo(PATH)).withRequestBody(containing(messageId))).size();
    }

    private void awaitStatus(String status) {
        awaitStatus(status, Duration.ofSeconds(10));
    }

    private void awaitStatus(String status, Duration within) {
        Await.until("status " + status + " for " + id, within, () -> find(id) != null
                && status.equals(find(id).getString("status")));
    }

    /** The queue is empty once every delivered copy has been acknowledged. */
    private void awaitAcknowledged() throws IOException {
        Await.until("no unacknowledged messages on " + QUEUE, () -> {
            try {
                return broker.channel.messageCount(QUEUE) == 0;
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        });
    }

    private Document find(String messageId) {
        return messages.find(Filters.eq("_id", messageId)).first();
    }

    /** Makes every write fail whose document does not match; an empty filter accepts all again. */
    private void refuseWrites(Document accepted) {
        database.runCommand(new Document("collMod", "messages").append("validator", accepted));
    }
}
