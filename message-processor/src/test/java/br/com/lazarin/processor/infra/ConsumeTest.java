package br.com.lazarin.processor.infra;

import static br.com.lazarin.processor.infra.Bodies.MESSAGE_ID;
import static br.com.lazarin.processor.infra.Bodies.VALID;
import static org.assertj.core.api.Assertions.assertThat;

import com.rabbitmq.client.GetResponse;
import io.quarkus.test.junit.QuarkusTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jboss.logmanager.ExtHandler;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Spec S6: what the Processor does with what arrives on {@code message-processor.messages}. */
@QuarkusTest
class ConsumeTest {

    private static final String DEAD_LETTERS = "messages.dlq";
    private static final String MALFORMED = "{\"source\":\"+5511999998888\",";

    private final List<ExtLogRecord> logged = new CopyOnWriteArrayList<>();
    private final ExtHandler capture = new ExtHandler() {
        @Override
        protected void doPublish(ExtLogRecord record) {
            record.copyAll();
            logged.add(record);
        }
    };
    private final Logger consumerLog = Logger.getLogger(MessageConsumer.class.getName());
    private Broker broker;

    @BeforeEach
    void connect() throws IOException, TimeoutException {
        broker = new Broker();
        broker.channel.queuePurge(DEAD_LETTERS);
        consumerLog.addHandler(capture);
    }

    @AfterEach
    void disconnect() throws IOException, TimeoutException {
        consumerLog.removeHandler(capture);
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

        assertThat(logged).filteredOn(record -> record.getLevel().intValue() >= Level.SEVERE.intValue())
                .singleElement()
                .satisfies(record -> {
                    assertThat(record.getMdc("messageId")).isEqualTo(MESSAGE_ID);
                    assertThat(record.getFormattedMessage()).doesNotContain("99999");
                    assertThat(record.getThrown()).isNull();
                });
    }

    @Test
    void keepsTheMessageIdOnWhatTheConnectorLogsWhileRejecting() throws Exception {
        Logger connectorLog = Logger.getLogger("io.smallrye.reactive.messaging.rabbitmq");
        connectorLog.addHandler(capture);
        try {
            broker.publish("messages", MESSAGE_ID, MALFORMED);
            broker.take(DEAD_LETTERS);
        } finally {
            connectorLog.removeHandler(capture);
        }

        assertThat(logged).filteredOn(record -> record.getLoggerName().startsWith(connectorLog.getName()))
                .isNotEmpty()
                .allSatisfy(record -> assertThat(record.getMdc("messageId")).isEqualTo(MESSAGE_ID));
    }

    @Test
    void doesNotLogAnAmqpMessageIdThatIsNotAUuid() throws Exception {
        broker.publish("messages", "+5511999998888", MALFORMED);
        broker.take(DEAD_LETTERS);

        assertThat(logged).isNotEmpty().allSatisfy(record -> {
            assertThat(record.getMdc("messageId")).isNullOrEmpty();
            assertThat(record.getFormattedMessage()).doesNotContain("99999");
        });
    }

    @Test
    void logsReceiptWithTheMessageId() throws Exception {
        broker.publish("messages", MESSAGE_ID, VALID);
        broker.publish("messages", MESSAGE_ID, MALFORMED);
        broker.take(DEAD_LETTERS);

        assertThat(logged).filteredOn(record -> record.getFormattedMessage().equals("Message received"))
                .singleElement()
                .satisfies(record -> assertThat(record.getMdc("messageId")).isEqualTo(MESSAGE_ID));
    }
}
