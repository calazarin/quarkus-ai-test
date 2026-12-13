package br.com.lazarin.bff.infra;

import static br.com.lazarin.bff.Submissions.PRIVATE_VALUES;
import static br.com.lazarin.bff.Submissions.VALID;
import static br.com.lazarin.bff.Submissions.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

import br.com.lazarin.bff.CapturedLog;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import java.util.Map;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

/** Spec S4: without a broker there is no confirm, so a Submission is answered {@code 503}. */
@QuarkusTest
@TestProfile(UnreachableBrokerTest.NoBroker.class)
class UnreachableBrokerTest {

    public static class NoBroker implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // Naming a host turns Dev Services off; nothing listens on port 1.
            return Map.of(
                    "rabbitmq-host", "127.0.0.1",
                    "rabbitmq-port", "1",
                    "bff.publish.confirm-timeout", "200ms");
        }
    }

    // Twice: an earlier unconfirmed publish must not change how the next one is answered.
    @RepeatedTest(2)
    void answers503AfterTheConfirmTimeout() {
        post(VALID).statusCode(503)
                .contentType(ContentType.JSON)
                .body("error", is("broker_unavailable"));
    }

    @Test
    void logsTheFailedPublishWithMessageIdAndCause() {
        try (CapturedLog log = CapturedLog.start()) {
            post(VALID).statusCode(503);

            assertThat(log.fromService()).singleElement().satisfies(line -> {
                assertThat(line.getFormattedMessage()).startsWith("Publish failed: no broker confirm");
                assertThat(line.getLevel().getName()).isEqualTo("WARN");
                assertThat(line.getMdc("messageId")).isNotNull();
                assertThat(line.getThrown()).isNotNull();
            });
            log.assertNothingPrivate(PRIVATE_VALUES);
        }
    }
}
