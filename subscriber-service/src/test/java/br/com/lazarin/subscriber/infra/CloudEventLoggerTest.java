package br.com.lazarin.subscriber.infra;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.lazarin.subscriber.domain.Message;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Spec S9: the CloudEvent envelope. */
class CloudEventLoggerTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-01T12:00:00.170Z");

    private final CloudEventLogger logger = new CloudEventLogger();

    private static Message message(String originalText, String translatedText) {
        return new Message("3f2b8c1e-0000-4000-8000-000000000001", "+5511999998888", "+5521988887777",
                originalText, translatedText, Instant.parse("2026-12-01T12:00:00Z"));
    }

    private JsonNode envelopeOf(Message message) throws JsonProcessingException {
        return JSON.readTree(logger.envelope(message, RECEIVED_AT));
    }

    @Test
    void hasExactlyTheSpecifiedAttributesWithMaskedPhones() throws JsonProcessingException {
        assertThat(envelopeOf(message("Olá", "Hello"))).isEqualTo(JSON.readTree("""
                {"specversion":"1.0",
                 "id":"3f2b8c1e-0000-4000-8000-000000000001",
                 "source":"/message-processor",
                 "type":"br.com.lazarin.message.received",
                 "subject":"+55219****7777",
                 "time":"2026-12-01T12:00:00.17Z",
                 "datacontenttype":"application/json",
                 "data":{
                   "messageId":"3f2b8c1e-0000-4000-8000-000000000001",
                   "source":"+55119****8888",
                   "destination":"+55219****7777",
                   "originalText":"Olá",
                   "translatedText":"Hello",
                   "submittedAt":"2026-12-01T12:00:00Z"}}"""));
    }

    @Test
    void omitsAbsentTranslatedText() throws JsonProcessingException {
        assertThat(envelopeOf(message("Olá", null)).get("data").has("translatedText")).isFalse();
    }

    @Test
    void staysOnOneLineWhateverTheText() throws JsonProcessingException {
        Message multiline = message("first\nsecond", null);

        assertThat(logger.envelope(multiline, RECEIVED_AT)).doesNotContain("\n");
        assertThat(envelopeOf(multiline).at("/data/originalText").asText()).isEqualTo("first\nsecond");
    }
}
