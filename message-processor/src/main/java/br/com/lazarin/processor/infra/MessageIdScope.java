package br.com.lazarin.processor.infra;

import org.jboss.logging.MDC;

/**
 * The one owner of the {@code messageId} MDC key in the Processor (spec S11).
 * Puts a Message ID in the MDC of the current thread until closed, then puts
 * back whatever was there before. Handling a Message continues on threads other
 * than the one that consumed it, so every step that logs opens its own scope.
 */
final class MessageIdScope implements AutoCloseable {

    private static final String KEY = "messageId";

    private final Object previous;

    private MessageIdScope(String messageId) {
        previous = MDC.get(KEY);
        if (messageId != null) {
            MDC.put(KEY, messageId);
        }
    }

    /** A scope for this Message ID; {@code null} when no Message ID is known, so nothing is put. */
    static MessageIdScope of(String messageId) {
        return new MessageIdScope(messageId);
    }

    @Override
    public void close() {
        if (previous == null) {
            MDC.remove(KEY);
        } else {
            MDC.put(KEY, previous);
        }
    }
}
