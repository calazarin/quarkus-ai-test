package br.com.lazarin.processor.infra;

import br.com.lazarin.processor.domain.Message;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A Message as the Subscriber receives it (spec S8): the S1 field names, with
 * an absent {@code translatedText} left out rather than sent as {@code null}.
 * The wire form is this module's knowledge, so the domain Message carries no
 * Jackson annotations.
 */
public record SubscriberBody(
        String messageId,
        String source,
        String destination,
        String originalText,
        @JsonInclude(JsonInclude.Include.NON_NULL) String translatedText,
        String submittedAt) {

    static SubscriberBody of(Message message) {
        return new SubscriberBody(
                message.messageId().toString(),
                message.source(),
                message.destination(),
                message.originalText(),
                message.translatedText(),
                message.submittedAt().toString());
    }
}
