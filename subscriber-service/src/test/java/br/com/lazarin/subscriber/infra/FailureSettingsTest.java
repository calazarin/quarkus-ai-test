package br.com.lazarin.subscriber.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Spec S10: the accepted configuration values. */
class FailureSettingsTest {

    private static final Duration DELAY = Duration.ofSeconds(5);

    @ParameterizedTest
    @CsvSource({"none, NONE", "4xx, CLIENT_ERROR", "5xx, SERVER_ERROR", "timeout, TIMEOUT"})
    void readsEveryFailMode(String configured, FailMode mode) {
        assertThat(new FailureSettings(configured, 1.0, DELAY).failMode()).isEqualTo(mode);
    }

    @ParameterizedTest
    @ValueSource(strings = {"500", "NONE", "slow"})
    void rejectsAnUnknownFailMode(String configured) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FailureSettings(configured, 1.0, DELAY))
                .withMessageContaining("none, 4xx, 5xx, timeout");
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, 0.25, 1.0})
    void acceptsAProbability(double rate) {
        assertThat(new FailureSettings("none", rate, DELAY).failRate()).isEqualTo(rate);
    }

    @ParameterizedTest
    @ValueSource(doubles = {-0.1, 1.1, 50, Double.NaN})
    void rejectsWhatIsNotAProbability(double rate) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FailureSettings("none", rate, DELAY))
                .withMessageContaining("subscriber.fail-rate");
    }

    @Test
    void rejectsANegativeDelay() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FailureSettings("timeout", 1.0, Duration.ofSeconds(-5)))
                .withMessageContaining("subscriber.fail-delay");
    }
}
