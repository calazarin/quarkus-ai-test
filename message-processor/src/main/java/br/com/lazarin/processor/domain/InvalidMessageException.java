package br.com.lazarin.processor.domain;

/**
 * What arrived is not a usable Message. The reason names the broken rule and
 * never quotes the input, so it is safe to log.
 */
public class InvalidMessageException extends RuntimeException {

    public InvalidMessageException(String reason) {
        super(reason);
    }
}
