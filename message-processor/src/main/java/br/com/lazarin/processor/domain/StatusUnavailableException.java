package br.com.lazarin.processor.domain;

import java.util.UUID;

/**
 * The record of a Message could not be read because the store did not answer
 * (spec S16). The Message may well be recorded; the query can be asked again.
 */
public class StatusUnavailableException extends RuntimeException {

    private final UUID messageId;

    public StatusUnavailableException(UUID messageId, Throwable cause) {
        super(cause);
        this.messageId = messageId;
    }

    public UUID messageId() {
        return messageId;
    }
}
