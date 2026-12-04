package br.com.lazarin.subscriber.api;

import static br.com.lazarin.subscriber.api.MessageResourceTest.deliver;
import static br.com.lazarin.subscriber.api.MessageResourceTest.withMessageId;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.lazarin.subscriber.CapturedLog;
import br.com.lazarin.subscriber.infra.CloudEventLogger;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jboss.logmanager.ExtLogRecord;
import org.jboss.logmanager.formatters.PatternFormatter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Spec S9 and S11: what a Delivery leaves in the log. */
@QuarkusTest
class DeliveryLogTest {

    private static final Pattern RAW_PHONE = Pattern.compile("\\+55\\d{11}");

    private CapturedLog log;

    // Not a field initializer: Quarkus constructs a second, discarded instance whose capture nobody would close.
    @BeforeEach
    void startCapturing() {
        log = CapturedLog.start();
    }

    @AfterEach
    void stopCapturing() {
        log.close();
    }

    /** Everything of a log line that can carry content: MDC, message and the whole exception chain. */
    private static String everything(ExtLogRecord record) {
        return new PatternFormatter("%X %s%e").format(record);
    }

    @Test
    void logsOneInfoCloudEventPerDeliveryIncludingDuplicates() {
        String messageId = UUID.randomUUID().toString();
        Instant before = Instant.now();

        deliver(withMessageId(messageId)).then().statusCode(202);
        deliver(withMessageId(messageId)).then().statusCode(202);

        assertThat(log.from(CloudEventLogger.class)).hasSize(2).allSatisfy(line -> {
            assertThat(line.getLevel().getName()).isEqualTo("INFO");
            assertThat(line.getMdc("messageId")).isEqualTo(messageId);
            JsonPath event = JsonPath.from(CapturedLog.text(line));
            assertThat(event.getString("id")).isEqualTo(messageId);
            assertThat(Instant.parse(event.getString("time"))).isBetween(before, Instant.now());
        });
    }

    @Test
    void logsReceiptWithMessageId() {
        String messageId = UUID.randomUUID().toString();

        deliver(withMessageId(messageId)).then().statusCode(202);

        assertThat(log.records())
                .filteredOn(r -> CapturedLog.text(r).equals("Delivery received"))
                .singleElement()
                .satisfies(line -> assertThat(line.getMdc("messageId")).isEqualTo(messageId));
    }

    @Test
    void neverLogsARawPhone() {
        deliver(withMessageId(UUID.randomUUID().toString())).then().statusCode(202);
        deliver(withMessageId(UUID.randomUUID().toString()).replace("\"destination\"", "\"other\""))
                .then().statusCode(400);

        assertThat(log.records()).isNotEmpty()
                .allSatisfy(record -> assertThat(everything(record)).doesNotContainPattern(RAW_PHONE));
    }
}
