package br.com.lazarin.processor.infra;

import org.jboss.logging.MDC;

/**
 * The one owner of the {@code messageId} MDC key in the Processor (spec S11).
 * Puts a Message ID in the MDC of the current thread until closed. Handling a
 * Message continues on threads other than the one that consumed it, so every
 * step that logs opens its own scope.
 */
final class MessageIdScope implements AutoCloseable {

    private static final String KEY = "messageId";

    private MessageIdScope(String messageId) {
        MDC.put(KEY, messageId);
    }

    static MessageIdScope of(String messageId) {
        return new MessageIdScope(messageId);
    }

    @Override
    public void close() {
        MDC.remove(KEY);
    }
}
