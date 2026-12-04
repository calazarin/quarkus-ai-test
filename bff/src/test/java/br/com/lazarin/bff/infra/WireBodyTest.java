package br.com.lazarin.bff.infra;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.lazarin.bff.domain.Message;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Spec S11: the wire body is handed to the broker library, which may print it. */
class WireBodyTest {

    @Test
    void printsOnlyItsMessageId() {
        UUID messageId = UUID.randomUUID();
        Message message = new Message(
                messageId, "+5511999998888", "+5521988887777", "Olá", "Hello", Instant.EPOCH);

        assertThat(MessagePublisher.Body.of(message)).hasToString("Body[messageId=" + messageId + "]");
    }
}
