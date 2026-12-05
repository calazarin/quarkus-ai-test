package br.com.lazarin.processor.infra;

/**
 * A Delivery could not be completed: an Attempt failed in a way worth retrying,
 * or the Delivery was abandoned. The message names what the Subscriber answered
 * or what went wrong. It never quotes the Message, so it is safe in logs and in
 * the broker's rejection (spec S11).
 */
class DeliveryFailedException extends RuntimeException {

    DeliveryFailedException(String reason, Throwable cause) {
        super(reason, cause);
    }
}
