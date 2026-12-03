package br.com.lazarin.subscriber.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Spec S2: masking for logs. */
class PhoneMaskTest {

    @ParameterizedTest
    @CsvSource({
        "+5511999998888, +55119****8888",
        "+5521988887777, +55219****7777",
        "11999998888,    119999*8888",
        "1234567890,     **********",
        "123,            ***",
        "'',             ''"
    })
    void keepsOnlyTheEnds(String phone, String masked) {
        assertThat(PhoneMask.mask(phone)).isEqualTo(masked);
    }

    @Test
    void masksNullAsEmpty() {
        assertThat(PhoneMask.mask(null)).isEmpty();
    }
}
