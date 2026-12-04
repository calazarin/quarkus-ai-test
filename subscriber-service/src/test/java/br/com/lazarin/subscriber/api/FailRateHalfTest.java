package br.com.lazarin.subscriber.api;

import static br.com.lazarin.subscriber.api.MessageResourceTest.VALID;
import static br.com.lazarin.subscriber.api.MessageResourceTest.deliver;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Spec S10: a partial rate affects only some requests. */
@QuarkusTest
@TestProfile(FailRateHalfTest.Profile.class)
class FailRateHalfTest {

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("subscriber.fail-mode", "5xx", "subscriber.fail-rate", "0.5");
        }
    }

    // With 60 requests, a correct service fails this test once in 2^59 runs.
    @Test
    void affectsSomeRequestsAndNotOthers() {
        Set<Integer> statuses = new HashSet<>();
        for (int i = 0; i < 60; i++) {
            statuses.add(deliver(VALID)
                    .statusCode());
        }

        assertThat(statuses).containsExactlyInAnyOrder(202, 503);
    }
}
