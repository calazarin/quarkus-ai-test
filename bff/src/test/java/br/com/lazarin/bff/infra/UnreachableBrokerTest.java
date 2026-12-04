package br.com.lazarin.bff.infra;

import static br.com.lazarin.bff.Submissions.VALID;
import static br.com.lazarin.bff.Submissions.post;
import static org.hamcrest.Matchers.is;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import java.util.Map;
import org.junit.jupiter.api.RepeatedTest;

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
}
