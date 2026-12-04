package br.com.lazarin.subscriber.api;

import static br.com.lazarin.subscriber.api.MessageResourceTest.VALID;
import static br.com.lazarin.subscriber.api.MessageResourceTest.deliver;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Spec S10: rate 0 affects nothing. */
@QuarkusTest
@TestProfile(FailRateZeroTest.Profile.class)
class FailRateZeroTest {

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("subscriber.fail-mode", "5xx", "subscriber.fail-rate", "0.0");
        }
    }

    @Test
    void affectsNoRequest() {
        for (int i = 0; i < 20; i++) {
            deliver(VALID)
                    .then().statusCode(202);
        }
    }
}
