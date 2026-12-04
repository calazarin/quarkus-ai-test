package br.com.lazarin.bff.domain;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.lazarin.bff.domain.Message.Submission;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class MessageTest {

    private static final Instant NOW = Instant.parse("2026-01-02T03:04:05.123Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private static Submission submit(String source, String destination, String original, String translated) {
        return Message.submit(CLOCK, source, destination, original, translated);
    }

    private static Message accepted(Submission submission) {
        assertThat(submission).isInstanceOf(Submission.Accepted.class);
        return ((Submission.Accepted) submission).message();
    }

    private static List<FieldError> rejected(Submission submission) {
        assertThat(submission).isInstanceOf(Submission.Rejected.class);
        return ((Submission.Rejected) submission).errors();
    }

    @Test
    void acceptsValidInputAndNormalizesIt() {
        Message m = accepted(submit("(11) 99999-8888", "21988887777", "  Olá  ", " Hello "));

        assertThat(m.messageId().version()).isEqualTo(4);
        assertThat(m.source()).isEqualTo("+5511999998888");
        assertThat(m.destination()).isEqualTo("+5521988887777");
        assertThat(m.originalText()).isEqualTo("Olá");
        assertThat(m.translatedText()).isEqualTo("Hello");
        assertThat(m.submittedAt()).isEqualTo(NOW);
    }

    @Test
    void printsOnlyItsMessageId() {
        Message m = accepted(submit("11999998888", "21988887777", "Olá", "Hello"));

        assertThat(m).hasToString("Message[messageId=" + m.messageId() + "]");
    }

    @Test
    void submittedAtIsTruncatedToMilliseconds() {
        Clock micros = Clock.fixed(Instant.parse("2026-01-02T03:04:05.123456Z"), ZoneOffset.UTC);
        Message m = accepted(Message.submit(micros, "11999998888", "11999998888", "a", null));
        assertThat(m.submittedAt()).isEqualTo(NOW);
    }

    @Test
    void eachSubmissionGetsANewMessageId() {
        assertThat(accepted(submit("11999998888", "11999998888", "a", null)).messageId())
                .isNotEqualTo(accepted(submit("11999998888", "11999998888", "a", null)).messageId());
    }

    @Test
    void sourceMayEqualDestinationAndTextsMayBeEqual() {
        Message m = accepted(submit("11999998888", "11999998888", "same", "same"));
        assertThat(m.source()).isEqualTo(m.destination());
        assertThat(m.translatedText()).isEqualTo("same");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void blankTranslatedTextMeansAbsent(String translated) {
        assertThat(accepted(submit("11999998888", "11999998888", "a", translated)).translatedText()).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void blankOriginalTextIsRejected(String original) {
        assertThat(rejected(submit("11999998888", "11999998888", original, null)))
                .containsExactly(new FieldError("originalText", "is required"));
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", " ", " ", "  \t  "})
    void unicodeSpacesAloneAreBlank(String blank) {
        assertThat(rejected(submit("11999998888", "11999998888", blank, null)))
                .containsExactly(new FieldError("originalText", "is required"));
        assertThat(accepted(submit("11999998888", "11999998888", "a", blank)).translatedText()).isNull();
    }

    @Test
    void unicodeSpacesAreTrimmedOnlyAtTheEdges() {
        Message m = accepted(submit("11999998888", "11999998888", " a b ", null));
        assertThat(m.originalText()).isEqualTo("a b");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\ud800", "a\udc00b", "ok\ud83d", "\ude00\ud83d"})
    void unpairedSurrogatesAreRejected(String broken) {
        assertThat(rejected(submit("11999998888", "11999998888", broken, broken)))
                .containsExactly(
                        new FieldError("originalText", "contains invalid characters"),
                        new FieldError("translatedText", "contains invalid characters"));
    }

    @Test
    void textLengthIsCountedInCodePointsAfterTrim() {
        String max = "😀".repeat(1000); // 2000 UTF-16 units, 1000 code points
        assertThat(accepted(submit("11999998888", "11999998888", " " + max + " ", max)).originalText())
                .isEqualTo(max);

        List<FieldError> errors = rejected(submit("11999998888", "11999998888", max + "x", max + "x"));
        assertThat(errors).extracting(FieldError::field).containsExactly("originalText", "translatedText");
    }

    @Test
    void reportsEveryInvalidFieldInFieldOrder() {
        List<FieldError> errors = rejected(submit("123", "(11) 3333-4444", "", "x".repeat(1001)));
        assertThat(errors).extracting(FieldError::field)
                .containsExactly("source", "destination", "originalText", "translatedText");
    }
}
