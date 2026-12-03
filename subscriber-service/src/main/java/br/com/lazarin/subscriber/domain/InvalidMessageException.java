package br.com.lazarin.subscriber.domain;

/**
 * A received Message is missing or has blank required content. The API layer
 * answers it with {@code 400}.
 */
public class InvalidMessageException extends RuntimeException {

    public InvalidMessageException(String reason) {
        super(reason);
    }
}
