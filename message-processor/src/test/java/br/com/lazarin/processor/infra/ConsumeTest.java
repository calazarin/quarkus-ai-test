package br.com.lazarin.processor.infra;

import static br.com.lazarin.processor.infra.Bodies.MESSAGE_ID;
import static br.com.lazarin.processor.infra.Bodies.VALID;
import static br.com.lazarin.processor.infra.Broker.DEAD_LETTERS;
import static org.assertj.core.api.Assertions.assertThat;

import com.rabbitmq.client.GetResponse;
import io.quarkus.test.junit.QuarkusTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Spec S6: what the Processor does with what arrives on {@code message-processor.messages}. */
@QuarkusTest
class ConsumeTest {

    private static final String MALFORMED = "{\"source\":\"+5511999998888\",";

    private CapturedLog consumerLog;
    private Broker broker;

    @BeforeEach
    void connect() throws IOException, TimeoutException {
        broker = new Broker();
        broker.channel.queuePurge(DEAD_LETTERS);
        consumerLog = new CapturedLog(MessageConsumer.class.getName());
    }

    @AfterEach
    void disconnect() throws IOException, TimeoutException {
        consumerLog.close();
        broker.close();
    }

    private static String text(GetResponse response) {
        return new String(response.getBody(), StandardCharsets.UTF_8);
    }

    @Test
    void deadLettersAMalformedBodyUntouched() throws Exception {
        broker.publish("messages", MESSAGE_ID, MALFORMED);

        assertThat(text(broker.take(DEAD_LETTERS))).isEqualTo(MALFORMED);
    }

    @Test
    void deadLettersABodyThatBreaksAnInvariant() throws Exception {
        String incomplete = VALID.replace("\"originalText\":\"Olá\",", "");

        broker.publish("messages", MESSAGE_ID, incomplete);

        assertThat(text(broker.take(DEAD_LETTERS))).isEqualTo(incomplete);
    }

    @Test
    void acknowledgesAUsableMessage() throws Exception {
        // More than the prefetch of 10: if these stayed unacknowledged, the marker would never be consumed.
        for (int i = 0; i < 15; i++) {
            broker.publish("messages", MESSAGE_ID, VALID);
        }
        broker.publish("messages", MESSAGE_ID, MALFORMED);

        assertThat(text(broker.take(DEAD_LETTERS))).isEqualTo(MALFORMED);
        assertThat(broker.channel.messageCount(DEAD_LETTERS)).isZero();
    }

    @Test
    void logsARejectionAtErrorWithTheMessageIdAndWithoutTheBody() throws Exception {
        broker.publish("messages", MESSAGE_ID, MALFORMED);
        broker.take(DEAD_LETTERS);

        assertThat(consumerLog.errors())
                .singleElement()
                .satisfies(record -> {
                    assertThat(record.getMdc("messageId")).isEqualTo(MESSAGE_ID);
                    assertThat(record.getFormattedMessage()).doesNotContain("99999");
                    assertThat(record.getThrown()).isNull();
                });
    }

    @Test
    void keepsTheMessageIdOnWhatTheConnectorLogsWhileRejecting() throws Exception {
        try (CapturedLog connectorLog = new CapturedLog("io.smallrye.reactive.messaging.rabbitmq")) {
            broker.publish("messages", MESSAGE_ID, MALFORMED);
            broker.take(DEAD_LETTERS);

            assertThat(connectorLog.records()).isNotEmpty()
                    .allSatisfy(record -> assertThat(record.getMdc("messageId")).isEqualTo(MESSAGE_ID));
        }
    }

    @Test
    void doesNotLogAnAmqpMessageIdThatIsNotAUuid() throws Exception {
        broker.publish("messages", "+5511999998888", MALFORMED);
        broker.take(DEAD_LETTERS);

        // Only the rejection: Messages of earlier tests may still be logging their receipt.
        assertThat(consumerLog.errors()).singleElement()
                .satisfies(record -> assertThat(record.getMdc("messageId")).isNullOrEmpty());
        consumerLog.assertNeverShows("+55119");
    }

    @Test
    void logsReceiptWithTheMessageIdAndMaskedPhones() throws Exception {
        broker.publish("messages", MESSAGE_ID, VALID);

        Await.until("a receipt line", () -> consumerLog.records().stream()
                .anyMatch(record -> record.getFormattedMessage().equals(
                                "Message received (source +55119****8888, destination +55219****7777)")
                        && MESSAGE_ID.equals(record.getMdc("messageId"))));
        consumerLog.assertNeverShows("+5511999998888", "+5521988887777");
    }
}
