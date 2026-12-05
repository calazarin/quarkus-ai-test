package br.com.lazarin.processor.domain;

/**
 * What one Attempt at Delivery achieved (spec S6). Decided from the
 * Subscriber's HTTP status: a 2xx delivers, a 5xx is worth another Attempt, and
 * any other answer abandons the Delivery at once, since the Subscriber refused
 * the Message itself. A timeout or a connection error has no status; the caller
 * classifies it as {@link #RETRY}.
 */
public enum AttemptOutcome {

    /** The Subscriber accepted the Message (2xx). */
    DELIVERED,

    /** Another Attempt may succeed (5xx, timeout, connection error). */
    RETRY,

    /** No further Attempt: the Subscriber answered with something other than 2xx or 5xx. */
    ABANDON;

    /** The outcome of an Attempt that got an HTTP answer with this status. */
    public static AttemptOutcome ofStatus(int httpStatus) {
        if (httpStatus >= 200 && httpStatus < 300) {
            return DELIVERED;
        }
        if (httpStatus >= 500 && httpStatus < 600) {
            return RETRY;
        }
        return ABANDON;
    }
}
