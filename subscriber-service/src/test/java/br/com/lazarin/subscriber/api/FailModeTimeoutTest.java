package br.com.lazarin.subscriber.api;

import static br.com.lazarin.subscriber.api.MessageResourceTest.deliver;
import static br.com.lazarin.subscriber.api.MessageResourceTest.withMessageId;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.lazarin.subscriber.CapturedLog;
import br.com.lazarin.subscriber.infra.CloudEventLogger;
import br.com.lazarin.subscriber.infra.FailureInjection;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Spec S10: {@code timeout} delays the answer, then accepts the Delivery. */
@QuarkusTest
@TestProfile(FailModeTimeoutTest.Profile.class)
class FailModeTimeoutTest {

    private static final Duration DELAY = Duration.ofMillis(500);

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("subscriber.fail-mode", "timeout", "subscriber.fail-delay", "500ms");
        }
    }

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

    @Test
    void delaysThenAcceptsAndLogsTheCloudEventAfterTheWarning() {
        String messageId = UUID.randomUUID().toString();
        long start = System.nanoTime();

        deliver(withMessageId(messageId))
                .then().statusCode(202);

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(DELAY);
        ExtLogRecord warning = onlyLineFrom(FailureInjection.class);
        assertThat(warning.getLevel().getName()).isEqualTo("WARN");
        assertThat(warning.getMdc("messageId")).isEqualTo(messageId);
        assertThat(Duration.between(warning.getInstant(), onlyLineFrom(CloudEventLogger.class).getInstant()))
                .isGreaterThanOrEqualTo(DELAY);
    }

    private ExtLogRecord onlyLineFrom(Class<?> logger) {
        assertThat(log.from(logger)).hasSize(1);
        return log.from(logger).getFirst();
    }
}
