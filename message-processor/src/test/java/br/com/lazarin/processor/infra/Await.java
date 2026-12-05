package br.com.lazarin.processor.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.function.BooleanSupplier;

/** Waits for what the broker or the Processor does on its own threads. */
final class Await {

    private Await() {
    }

    /** Returns as soon as {@code met} answers true; fails if it does not within 10 seconds. */
    static void until(String expectation, BooleanSupplier met) {
        until(expectation, Duration.ofSeconds(10), met);
    }

    /** Returns as soon as {@code met} answers true; fails if it does not within {@code within}. */
    static void until(String expectation, Duration within, BooleanSupplier met) {
        long deadline = System.nanoTime() + within.toNanos();
        boolean done = met.getAsBoolean();
        while (!done && System.nanoTime() < deadline) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted awaiting " + expectation, interrupted);
            }
            done = met.getAsBoolean();
        }
        assertThat(done).as(expectation).isTrue();
    }
}
