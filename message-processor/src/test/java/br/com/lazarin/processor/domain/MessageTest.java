package br.com.lazarin.processor.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Spec S1: the invariants of a Message as the Processor receives it. */
class MessageTest {

    private static final UUID ID = UUID.fromString("8f1c2b9e-4d3a-4c55-9a1e-0b6f7d2c8a41");
    private static final Instant AT = Instant.parse("2026-12-01T12:00:00Z");
    private static final String SOURCE = "+5511999998888";
    private static final String DESTINATION = "+5521988887777";

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    void treatsBlankTranslatedTextAsAbsent(String blank) {
        assertThat(new Message(ID, SOURCE, DESTINATION, "Olá", blank, AT).translatedText()).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    void requiresSourceDestinationAndOriginalText(String missing) {
        assertThatThrownBy(() -> new Message(ID, missing, DESTINATION, "Olá", null, AT))
                .isInstanceOf(InvalidMessageException.class).hasMessage("source is required");
        assertThatThrownBy(() -> new Message(ID, SOURCE, missing, "Olá", null, AT))
                .isInstanceOf(InvalidMessageException.class).hasMessage("destination is required");
        assertThatThrownBy(() -> new Message(ID, SOURCE, DESTINATION, missing, null, AT))
                .isInstanceOf(InvalidMessageException.class).hasMessage("originalText is required");
    }

    @Test
    void requiresSubmissionTime() {
        assertThatThrownBy(() -> new Message(ID, SOURCE, DESTINATION, "Olá", null, null))
                .isInstanceOf(InvalidMessageException.class).hasMessage("submittedAt is required");
    }

    @Test
    void requiresAVersion4MessageId() {
        UUID version1 = UUID.fromString("8f1c2b9e-4d3a-1c55-9a1e-0b6f7d2c8a41");
        for (UUID id : new UUID[] {null, version1}) {
            assertThatThrownBy(() -> new Message(id, SOURCE, DESTINATION, "Olá", null, AT))
                    .isInstanceOf(InvalidMessageException.class).hasMessage("messageId must be a UUID v4");
        }
    }

    @Test
    void printsOnlyItsId() {
        assertThat(new Message(ID, SOURCE, DESTINATION, "Olá", "Hello", AT).toString())
                .isEqualTo("Message[messageId=" + ID + "]");
    }
}
