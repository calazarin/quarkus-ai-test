package br.com.lazarin.subscriber.api;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.lazarin.subscriber.infra.CloudEventLogger;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.regex.Pattern;
import org.jboss.logmanager.ExtLogRecord;
import org.jboss.logmanager.LogContext;
import org.jboss.logmanager.formatters.PatternFormatter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Spec S9 and S11: what a Delivery leaves in the log. */
@QuarkusTest
class DeliveryLogTest {

    private static final Pattern RAW_PHONE = Pattern.compile("\\+55\\d{11}");

    private final List<ExtLogRecord> records = new CopyOnWriteArrayList<>();

    private final Handler capture = new Handler() {
        @Override
        public void publish(LogRecord record) {
            ExtLogRecord extended = ExtLogRecord.wrap(record);
            // The MDC is read lazily from the logging thread: snapshot it before it is cleared.
            extended.copyMdc();
            records.add(extended);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @BeforeEach
    void startCapturing() {
        LogContext.getLogContext().getLogger("").addHandler(capture);
    }

    @AfterEach
    void stopCapturing() {
        LogContext.getLogContext().getLogger("").removeHandler(capture);
    }

    /** The message of a log line, without level, category or stack trace. */
    private static String text(ExtLogRecord record) {
        return new PatternFormatter("%s").format(record);
    }

    /** Everything of a log line that can carry content: MDC, message and the whole exception chain. */
    private static String everything(ExtLogRecord record) {
        return new PatternFormatter("%X %s%e").format(record);
    }

    private static String delivery(String messageId) {
        return MessageResourceTest.VALID.replace("3f2b8c1e-0000-4000-8000-000000000001", messageId);
    }

    private static void deliver(String body, int expectedStatus) {
        MessageResourceTest.json(body).when().post("/api/messages").then().statusCode(expectedStatus);
    }

    private List<ExtLogRecord> cloudEventLines() {
        return records.stream()
                .filter(r -> r.getLoggerName().equals(CloudEventLogger.class.getName()))
                .toList();
    }

    @Test
    void logsOneInfoCloudEventPerDeliveryIncludingDuplicates() {
        String messageId = UUID.randomUUID().toString();
        Instant before = Instant.now();

        deliver(delivery(messageId), 202);
        deliver(delivery(messageId), 202);

        assertThat(cloudEventLines()).hasSize(2).allSatisfy(line -> {
            assertThat(line.getLevel().getName()).isEqualTo("INFO");
            assertThat(line.getMdc("messageId")).isEqualTo(messageId);
            JsonPath event = JsonPath.from(text(line));
            assertThat(event.getString("id")).isEqualTo(messageId);
            assertThat(Instant.parse(event.getString("time"))).isBetween(before, Instant.now());
        });
    }

    @Test
    void neverLogsARawPhone() {
        deliver(delivery(UUID.randomUUID().toString()), 202);
        deliver(delivery(UUID.randomUUID().toString()).replace("\"destination\"", "\"other\""), 400);

        assertThat(records).isNotEmpty()
                .allSatisfy(record -> assertThat(everything(record)).doesNotContainPattern(RAW_PHONE));
    }
}
