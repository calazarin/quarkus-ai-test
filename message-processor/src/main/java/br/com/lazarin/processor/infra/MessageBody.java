package br.com.lazarin.processor.infra;

import br.com.lazarin.processor.domain.InvalidMessageException;
import br.com.lazarin.processor.domain.Message;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/** The wire form of a Message on the broker (spec S5): a JSON object with the S1 field names. */
final class MessageBody {

    // Its own mapper settings: the wire form must not change with how the application sets up Jackson.
    private static final ObjectReader JSON = new ObjectMapper()
            .reader()
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    // UUID.fromString also accepts shortened groups, which would not be the same id as text.
    private static final Pattern UUID_TEXT = Pattern.compile("\\p{XDigit}{8}(-\\p{XDigit}{4}){3}-\\p{XDigit}{12}");

    private MessageBody() {
    }

    /**
     * Reads a body as a Message. Unknown fields are ignored; every known field
     * must be a JSON string.
     *
     * @throws InvalidMessageException if the body is not such an object or
     *         breaks an invariant of {@link Message}
     */
    static Message parse(byte[] body) {
        JsonNode json = object(body);
        return new Message(
                uuid(text(json, "messageId")).orElse(null),
                text(json, "source"),
                text(json, "destination"),
                text(json, "originalText"),
                text(json, "translatedText"),
                instant(text(json, "submittedAt")));
    }

    /** The UUID written in {@code value}, if it is one in the canonical 36-character form. */
    static Optional<UUID> uuid(String value) {
        return value != null && UUID_TEXT.matcher(value).matches()
                ? Optional.of(UUID.fromString(value))
                : Optional.empty();
    }

    private static JsonNode object(byte[] body) {
        try {
            JsonNode json = JSON.readTree(body);
            if (json != null && json.isObject()) {
                return json;
            }
        } catch (JsonProcessingException malformed) {
            // Dropped on purpose: parser messages quote the body.
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        throw new InvalidMessageException("body is not a JSON object");
    }

    /** The field's string; {@code null} when the field is missing or {@code null}. */
    private static String text(JsonNode json, String field) {
        JsonNode value = json.path(field);
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            throw new InvalidMessageException(field + " must be a string");
        }
        return value.textValue();
    }

    private static Instant instant(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException unparseable) {
            throw new InvalidMessageException("submittedAt must be an ISO-8601 instant");
        }
    }
}
