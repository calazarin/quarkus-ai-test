package br.com.lazarin.processor.infra;

import br.com.lazarin.processor.domain.AttemptOutcome;

/**
 * What one Attempt at Delivery achieved (spec S6): its {@link AttemptOutcome}
 * and, unless delivered, the failure that explains it. The failure never quotes
 * the Message, so it is safe in logs and in the broker's rejection (spec S11).
 */
record AttemptResult(AttemptOutcome outcome, DeliveryFailedException failure) {

    static AttemptResult success() {
        return new AttemptResult(AttemptOutcome.DELIVERED, null);
    }

    boolean delivered() {
        return outcome == AttemptOutcome.DELIVERED;
    }

    /** Whether a later Attempt may succeed: a 5xx, a timeout or a connection error. */
    boolean retryable() {
        return outcome == AttemptOutcome.RETRY;
    }
}
