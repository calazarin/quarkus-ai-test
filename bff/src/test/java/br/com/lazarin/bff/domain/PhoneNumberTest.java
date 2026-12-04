package br.com.lazarin.bff.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PhoneNumberTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "(11) 99999-8888|+5511999998888",
            "11 999998888|+5511999998888",
            "+55 11 99999-8888|+5511999998888",
            "5511999998888|+5511999998888",
            "11.99999.8888|+5511999998888",
            "21988887777|+5521988887777",
            "55999998888|+5555999998888",
            "+55 55 99999-8888|+5555999998888",
            "5555999998888|+5555999998888",
            "99999999999|+5599999999999",
    })
    void normalizesLooseFormats(String raw, String expected) {
        assertThat(PhoneNumber.parse(raw)).contains(new PhoneNumber(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "(10) 99999-8888",
            "(20) 99999-8888",
            "(23) 99999-8888",
            "(36) 99999-8888",
            "(50) 99999-8888",
            "(52) 99999-8888",
            "(70) 99999-8888",
            "(72) 99999-8888",
            "(76) 99999-8888",
            "(78) 99999-8888",
            "(90) 99999-8888",
            "(01) 99999-8888",
            "(11) 3333-4444",
            "(11) 93333-4444 5",
            "(11) 9999-8888",
            "(11) 89999-8888",
            "+1 415 555 2671",
            "+55 11 99999-888a",
            "abc",
            "   ",
            "+55",
    })
    void rejectsInvalid(String raw) {
        assertThat(PhoneNumber.parse(raw)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void rejectsNullAndEmpty(String raw) {
        assertThat(PhoneNumber.parse(raw)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {11, 12, 13, 14, 15, 16, 17, 18, 19, 21, 22, 24, 27, 28, 31, 32, 33, 34, 35, 37, 38,
            41, 42, 43, 44, 45, 46, 47, 48, 49, 51, 53, 54, 55, 61, 62, 63, 64, 65, 66, 67, 68, 69,
            71, 73, 74, 75, 77, 79, 81, 82, 83, 84, 85, 86, 87, 88, 89, 91, 92, 93, 94, 95, 96, 97, 98, 99})
    void acceptsEveryAnatelAreaCode(int ddd) {
        assertThat(PhoneNumber.parse(ddd + "999998888")).isPresent();
    }

    @Test
    void exactlySixtySevenAreaCodesAreAccepted() {
        long accepted = IntStream.rangeClosed(10, 99)
                .filter(ddd -> PhoneNumber.parse(ddd + "999998888").isPresent())
                .count();
        assertThat(accepted).isEqualTo(67);
    }

    @Test
    void toleratesSurroundingWhitespace() {
        assertThat(PhoneNumber.parse(" (11) 99999-8888\n")).contains(new PhoneNumber("+5511999998888"));
        assertThat(PhoneNumber.parse("11\t999998888")).contains(new PhoneNumber("+5511999998888"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "11999998888", "+5511399998888"})
    void constructorRejectsNonNormalizedValues(String value) {
        assertThatThrownBy(() -> new PhoneNumber(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void masksKeepingDddFirstDigitAndLastFour() {
        assertThat(PhoneNumber.mask("+5511999998888")).isEqualTo("+55119****8888");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "abc",
            "11999998888",
            "5511999998888",
            "(11) 99999-8888",
            "+551199999888",
            "+55119999988880",
            "+4411999998888",
    })
    void masksEntirelyWhatIsNotShapedLikeANormalizedNumber(String value) {
        assertThat(PhoneNumber.mask(value)).isEqualTo("*".repeat(value.length()));
    }

    @Test
    void maskOfNullOrEmptyIsEmpty() {
        assertThat(PhoneNumber.mask(null)).isEmpty();
        assertThat(PhoneNumber.mask("")).isEmpty();
    }

    @Test
    void printsMasked() {
        assertThat(new PhoneNumber("+5511999998888")).hasToString("+55119****8888");
    }
}
