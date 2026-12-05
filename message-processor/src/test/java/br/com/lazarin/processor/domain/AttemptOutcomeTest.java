package br.com.lazarin.processor.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Spec S6: how an HTTP answer from the Subscriber decides the next step of a Delivery. */
class AttemptOutcomeTest {

    @ParameterizedTest
    @CsvSource({"200", "202", "299"})
    void aSuccessfulAnswerDelivers(int status) {
        assertThat(AttemptOutcome.ofStatus(status)).isEqualTo(AttemptOutcome.DELIVERED);
    }

    @ParameterizedTest
    @CsvSource({"500", "503", "599"})
    void aServerErrorIsRetried(int status) {
        assertThat(AttemptOutcome.ofStatus(status)).isEqualTo(AttemptOutcome.RETRY);
    }

    @ParameterizedTest
    @CsvSource({"400", "404", "499", "600"})
    void anyOtherAnswerIsAbandonedWithoutRetry(int status) {
        assertThat(AttemptOutcome.ofStatus(status)).isEqualTo(AttemptOutcome.ABANDON);
    }
}
