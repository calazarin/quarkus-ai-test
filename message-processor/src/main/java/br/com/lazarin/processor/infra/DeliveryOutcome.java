package br.com.lazarin.processor.infra;

/**
 * How a Delivery ended (spec S6): delivered, or abandoned after
 * {@code attempts} Attempts. An abandoned Delivery carries the failure that
 * ended it; a delivered one has none.
 */
record DeliveryOutcome(int attempts, Throwable failure) {

    static DeliveryOutcome delivered(int attempts) {
        return new DeliveryOutcome(attempts, null);
    }

    static DeliveryOutcome abandoned(int attempts, Throwable failure) {
        return new DeliveryOutcome(attempts, failure);
    }

    boolean delivered() {
        return failure == null;
    }
}
