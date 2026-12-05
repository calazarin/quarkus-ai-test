package br.com.lazarin.processor.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Spec S2: masking for logs, including values the Processor does not validate. */
class PhoneMaskTest {

    @ParameterizedTest
    @CsvSource({
        "+5511999998888,    +55119****8888",
        "+5521988887777,    +55219****7777",
        "11999998888,       ***********",
        "5511999998888,     *************",
        "+55 11 99999-8888, *****************",
        "+55(11)9999999,    **************",
        "+14155550123456,   ***************",
        "123,               ***",
        "'',                ''"
    })
    void masksAccordingToShape(String phone, String masked) {
        assertThat(PhoneMask.mask(phone)).isEqualTo(masked);
    }

    @Test
    void masksNullAsEmpty() {
        assertThat(PhoneMask.mask(null)).isEmpty();
    }
}
