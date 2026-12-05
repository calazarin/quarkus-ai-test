package br.com.lazarin.processor.infra;

import static br.com.lazarin.processor.infra.Bodies.MESSAGE_ID;
import static br.com.lazarin.processor.infra.Bodies.VALID;
import static br.com.lazarin.processor.infra.Broker.DEAD_LETTERS;
import static org.assertj.core.api.Assertions.assertThat;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Specs S6 and S7: how a usable Message is recorded before it is acknowledged. */
@QuarkusTest
class RecordingTest {

    @Inject
    MongoClient mongo;

    @Inject
    MessageStore store;

    private MongoDatabase database;
    private MongoCollection<Document> messages;
    private Broker broker;
    // Fresh for every test: Messages other tests published may still be being recorded.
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
    void recordsAMessageAndDeliversIt() throws Exception {
        // The Subscriber accepts every Message here (accept-all stub), so the record ends as DELIVERED, with one Attempt.
        Instant before = Instant.now().truncatedTo(ChronoUnit.MILLIS);

        broker.publish("messages", id, body);
        Await.until("status DELIVERED for " + id, () -> "DELIVERED".equals(status(id)));
        Document document = find(id);

        assertThat(document.getDate("receivedAt").toInstant()).isBetween(before, Instant.now());
        assertThat(document.getDate("deliveredAt").toInstant()).isBetween(before, Instant.now());
        document.remove("receivedAt");
        document.remove("deliveredAt");
        assertThat(document).isEqualTo(new Document("_id", id)
                .append("source", "+5511999998888")
                .append("destination", "+5521988887777")
                .append("originalText", "Olá")
                .append("translatedText", "Hello")
                .append("submittedAt", Date.from(Instant.parse("2026-12-01T12:00:00.120Z")))
                .append("status", "DELIVERED")
                .append("attempts", 1));
    }

    @Test
    void omitsAnAbsentTranslatedText() throws Exception {
        broker.publish("messages", id, body.replace("\"Hello\"", "\"  \""));

        assertThat(recorded(id)).doesNotContainKey("translatedText");
    }

    @Test
    void leavesARecordedMessageUntouched() {
        store.recordReceived(MessageBody.parse(body.getBytes(StandardCharsets.UTF_8)));
        messages.updateOne(Filters.eq("_id", id),
                Updates.combine(Updates.set("status", "DELIVERED"), Updates.set("attempts", 3)));
        Document before = find(id);

        store.recordReceived(MessageBody.parse(body.replace("Olá", "changed").getBytes(StandardCharsets.UTF_8)));

        assertThat(find(id)).isEqualTo(before);
    }

    @Test
    void acknowledgesRedeliveriesOfARecordedMessage() throws Exception {
        // More than the prefetch of 10: the next Message is consumed only if redeliveries get acknowledged.
        for (int i = 0; i < 15; i++) {
            broker.publish("messages", id, body);
        }
        String next = UUID.randomUUID().toString();
        broker.publish("messages", next, VALID.replace(MESSAGE_ID, next));
        recorded(next);

        assertThat(messages.countDocuments(Filters.eq("_id", id))).isEqualTo(1);
        assertThat(broker.channel.messageCount(DEAD_LETTERS)).isZero();
    }

    @Test
    void deadLettersAMessageWithAnInstantTooLargeToStore() throws Exception {
        String unstorable = body.replace("2026-12-01T12:00:00.120Z", "+1000000000-12-31T23:59:59Z");

        broker.publish("messages", id, unstorable);

        assertThat(broker.take(DEAD_LETTERS).getBody()).isEqualTo(unstorable.getBytes(StandardCharsets.UTF_8));
        assertThat(find(id)).isNull();
    }

    @Test
    void recordsNothingForAnUnusableBody() throws Exception {
        broker.publish("messages", id, body.replace("\"originalText\":\"Olá\",", ""));
        broker.take(DEAD_LETTERS);

        assertThat(find(id)).isNull();
    }

    @Test
    void deadLettersAMessageItCannotRecordWithoutLoggingItsContent() throws Exception {
        // MongoDB's report of a validation failure quotes the values it refused.
        refuseWrites(new Document("source", "nobody"));
        try (CapturedLog log = new CapturedLog("")) {
            broker.publish("messages", id, body);
            broker.take(DEAD_LETTERS);

            assertThat(log.errors()).singleElement().satisfies(record -> {
                assertThat(record.getMdc("messageId")).isEqualTo(id);
                assertThat(record.getFormattedMessage()).startsWith("Message not recorded");
            });
            log.assertNeverShows("99999", "Olá");
        } finally {
            refuseWrites(new Document());
        }
    }

    @Test
    void indexesStatusAndReceiptTime() {
        assertThat(messages.listIndexes().map(index -> index.get("key", Document.class)).into(new ArrayList<>()))
                .anySatisfy(key -> assertThat(key.entrySet())
                        .extracting(entry -> entry.getKey() + "=" + entry.getValue())
                        .containsExactly("status=1", "receivedAt=-1"));
    }

    private Document recorded(String messageId) {
        Await.until("a document for " + messageId, () -> find(messageId) != null);
        return find(messageId);
    }

    private Document find(String messageId) {
        return messages.find(Filters.eq("_id", messageId)).first();
    }

    private String status(String messageId) {
        Document document = find(messageId);
        return document == null ? null : document.getString("status");
    }

    /** Makes every write fail whose document does not match; an empty filter accepts all again. */
    private void refuseWrites(Document accepted) {
        database.runCommand(new Document("collMod", "messages").append("validator", accepted));
    }
}
