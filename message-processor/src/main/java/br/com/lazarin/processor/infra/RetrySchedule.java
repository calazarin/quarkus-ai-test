package br.com.lazarin.processor.infra;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.concurrent.ThreadLocalRandom;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * How long a Message waits between Attempts (spec S6, ADR-0005). The base delay
 * after Attempt {@code n} is {@code backoff * factor^(n-1)} milliseconds; each
 * base delay has its own retry queue (see {@link RetryTopology}), so a Message
 * waiting to retry sits in the broker and holds no worker thread.
 *
 * <p>Attempts are numbered from 1. Another Attempt may follow Attempt
 * {@code n} while {@link #retryAfter} allows it.
 */
@ApplicationScoped
final class RetrySchedule {

    private final int maxAttempts;
    private final long backoffMillis;
    private final long factor;
    private final long jitterMillis;
    private final String queuePrefix;

    RetrySchedule(
            @ConfigProperty(name = "processor.delivery.max-retries") int maxRetries,
            @ConfigProperty(name = "processor.delivery.backoff") long backoffMillis,
            @ConfigProperty(name = "processor.delivery.backoff-factor") long factor,
            @ConfigProperty(name = "processor.delivery.jitter") long jitterMillis,
            @ConfigProperty(name = "processor.retry.queue-prefix") String queuePrefix) {
        this.maxAttempts = maxRetries + 1;
        this.backoffMillis = backoffMillis;
        this.factor = factor;
        this.jitterMillis = jitterMillis;
        this.queuePrefix = queuePrefix;
    }

    /** Attempts allowed for one Delivery, the first included. */
    int maxAttempts() {
        return maxAttempts;
    }

    /** Whether another Attempt may follow Attempt {@code attempt}. */
    boolean retryAfter(int attempt) {
        return attempt < maxAttempts;
    }

    /** The base delay after Attempt {@code attempt}, without jitter, in milliseconds. */
    long baseDelayMillis(int attempt) {
        long delay = backoffMillis;
        for (int i = 1; i < attempt; i++) {
            delay *= factor;
        }
        return delay;
    }

    /**
     * The time a retry copy stays in its queue after Attempt {@code attempt}:
     * the base delay plus a random jitter of up to the configured jitter, in
     * milliseconds. Copies in one queue share a base delay, so one can wait
     * behind an earlier copy for at most the jitter.
     */
    long delayMillisAfter(int attempt) {
        return baseDelayMillis(attempt) + ThreadLocalRandom.current().nextLong(jitterMillis + 1);
    }

    /** The name of the retry queue for the base delay after Attempt {@code attempt}. */
    String queueAfter(int attempt) {
        return queuePrefix + baseDelayMillis(attempt);
    }
}
