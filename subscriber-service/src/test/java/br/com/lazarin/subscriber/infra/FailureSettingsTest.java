package br.com.lazarin.subscriber.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Spec S10: the accepted configuration values. */
class FailureSettingsTest {

    @ParameterizedTest
    @CsvSource({"none, NONE", "4xx, CLIENT_ERROR", "5xx, SERVER_ERROR", "timeout, TIMEOUT"})
    void readsEveryFailMode(String configured, FailMode mode) {
        assertThat(new FailMode.FromConfig().convert(configured)).isEqualTo(mode);
    }

    @ParameterizedTest
    @ValueSource(strings = {"500", "NONE", "slow"})
    void rejectsAnUnknownFailMode(String configured) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FailMode.FromConfig().convert(configured))
                .withMessageContaining("none, 4xx, 5xx, timeout");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.25", "1.0"})
    void readsAProbability(String configured) {
        assertThat(new FailureSettings.Probability().convert(configured))
                .isEqualTo(Double.parseDouble(configured));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.1", "1.1", "50", "NaN", "half"})
    void rejectsWhatIsNotAProbability(String configured) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FailureSettings.Probability().convert(configured));
    }
}
