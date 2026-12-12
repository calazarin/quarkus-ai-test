package br.com.lazarin.processor.infra;

import static br.com.lazarin.processor.infra.Bodies.VALID;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.UUID;
import org.bson.Document;
import org.junit.jupiter.api.Test;

/**
 * Spec S6 and ADR-0005: a Message waiting to retry must not hold up the others.
 * The Processor runs with one worker thread, the smallest pool it may have.
 * A Message whose Subscriber keeps answering 503 waits in retry queues for about
 * seven seconds; a second Message must still be delivered meanwhile.
 */
@QuarkusTest
@ConnectWireMock
@TestProfile(BackoffTest.OneWorker.class)
class BackoffTest {

    public static class OneWorker implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.thread-pool.max-threads", "1");
        }
    }

    @Inject
    MongoClient mongo;

    WireMock wiremock;

    @Test
    void aMessageInBackoffDoesNotHoldUpTheNextOne() throws Exception {
        String waiting = UUID.randomUUID().toString();
        String prompt = UUID.randomUUID().toString();
        wiremock.register(post(urlEqualTo("/api/messages")).withRequestBody(containing(waiting)).atPriority(1)
                .willReturn(aResponse().withStatus(503)));
        try (Broker broker = new Broker()) {
            broker.publish("messages", waiting, VALID.replace(Bodies.MESSAGE_ID, waiting));
            broker.publish("messages", prompt, VALID.replace(Bodies.MESSAGE_ID, prompt));

            Await.until("status DELIVERED for the prompt Message", () -> "DELIVERED".equals(status(prompt)));
            assertThat(status(waiting)).isEqualTo("RECEIVED");
        }
    }

    private String status(String messageId) {
        MongoCollection<Document> messages = mongo.getDatabase("message_delivery").getCollection("messages");
        Document document = messages.find(Filters.eq("_id", messageId)).first();
        return document == null ? null : document.getString("status");
    }
}
