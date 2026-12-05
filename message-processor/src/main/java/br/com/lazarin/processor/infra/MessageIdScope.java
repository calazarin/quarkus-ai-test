package br.com.lazarin.processor.infra;

import org.jboss.logging.MDC;

/**
 * Puts a Message ID in the MDC of the current thread until closed. Delivery
 * continues on threads other than the one that consumed the Message, so each
 * log call made there opens its own scope (spec S11).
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
