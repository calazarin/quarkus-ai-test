package br.com.lazarin.subscriber.api;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.Map;

@QuarkusTest
@TestProfile(FailMode4xxTest.Profile.class)
class FailMode4xxTest extends FailureInjectionStatusTest {

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("subscriber.fail-mode", "4xx");
        }
    }

    FailMode4xxTest() {
        super(400);
    }
}
