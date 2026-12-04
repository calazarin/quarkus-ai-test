package br.com.lazarin.processor.infra;

import static br.com.lazarin.processor.infra.Bodies.MESSAGE_ID;
import static br.com.lazarin.processor.infra.Bodies.VALID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.lazarin.processor.domain.InvalidMessageException;
import br.com.lazarin.processor.domain.Message;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Specs S1, S5 and S6: reading a broker message body as a Message. */
class MessageBodyTest {

    private static Message parse(String body) {
        return MessageBody.parse(body.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readsEveryField() {
        assertThat(parse(VALID)).isEqualTo(new Message(UUID.fromString(MESSAGE_ID), "+5511999998888",
                "+5521988887777", "Olá", "Hello", Instant.parse("2026-12-01T12:00:00.120Z")));
    }

    @Test
    void acceptsAnAbsentTranslatedTextAndUnknownFields() {
        Message message = parse(VALID.replace("\"translatedText\":\"Hello\"", "\"priority\":1"));

        assertThat(message.translatedText()).isNull();
    }

    static Stream<String> unusable() {
        return Stream.of(
                "",
                "not json",
                "null",
                "[]",
                "{}",
                VALID.substring(0, VALID.length() - 1),
                VALID + "{}",
                VALID.replace(MESSAGE_ID, "8f1c2b9e-4d3a-4c55-9a1e-b6f7d2c8a41"),
                VALID.replace("\"" + MESSAGE_ID + "\"", "7"),
                VALID.replace("\"+5511999998888\"", "5511999998888"),
                VALID.replace("\"Olá\"", "{}"),
                VALID.replace("\"Hello\"", "true"),
                VALID.replace("2026-12-01T12:00:00.120Z", "yesterday"),
                VALID.replace("\"originalText\":\"Olá\",", ""));
    }

    @ParameterizedTest
    @MethodSource("unusable")
    void rejectsAnUnusableBody(String body) {
        assertThatThrownBy(() -> parse(body)).isInstanceOf(InvalidMessageException.class);
    }

    @Test
    void rejectsBytesThatAreNotText() {
        // Looks like UTF-32 to the parser, then holds a code point that does not exist.
        byte[] body = {0, 0, 0, '{', 0x7f, -1, -1, -1};

        assertThatThrownBy(() -> MessageBody.parse(body)).isInstanceOf(InvalidMessageException.class);
    }

    @Test
    void neverQuotesTheBodyInTheReason() {
        for (String body : new String[] {
                "+5511999998888", VALID.replace("2026-12-01T12:00:00.120Z", "+5511999998888")}) {
            assertThatThrownBy(() -> parse(body))
                    .satisfies(failure -> assertThat(failure.getMessage()).doesNotContain("99999"))
                    .hasNoCause();
        }
    }
}
