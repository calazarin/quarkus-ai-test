package br.com.lazarin.processor.infra;

import br.com.lazarin.processor.domain.AttemptOutcome;
import io.smallrye.faulttolerance.api.ExponentialBackoff;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.Response;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.faulttolerance.Retry;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

/**
 * One Attempt at Delivery over HTTP, retried by MicroProfile Fault Tolerance
 * (ADR-0001, spec S6). The retry is declared on {@link #send}, so it is a bean
 * of its own: {@link SubscriberClient} calls it through the CDI proxy.
 *
 * <p>Retried: 5xx answers, timeouts and connection errors. Any other answer
 * returns its status, and {@link SubscriberClient} classifies it. Backoff is
 * scheduled, not slept, so a Message waiting to retry holds no thread.
 */
@ApplicationScoped
class SubscriberTransport {

    private static final Logger LOG = Logger.getLogger(SubscriberTransport.class);

    private final SubscriberApi api;
    private final int maxAttempts;
    private final long timeoutMillis;

    SubscriberTransport(
            @RestClient SubscriberApi api,
            @ConfigProperty(name = "processor.delivery.max-retries") int maxRetries,
            @ConfigProperty(name = "processor.delivery.timeout") long timeoutMillis) {
        this.api = api;
        this.maxAttempts = maxRetries + 1;
        this.timeoutMillis = timeoutMillis;
    }

    /**
     * Sends one Attempt. {@code attempts} counts the Attempts made for this
     * Delivery, this one included. The retry configuration is in
     * {@code application.properties} under the Fault Tolerance keys for this
     * method.
     *
     * @throws DeliveryFailedException (as the stage's failure) for a 5xx,
     *         a timeout or a connection error; Fault Tolerance retries these
     */
    @Retry(retryOn = DeliveryFailedException.class)
    @ExponentialBackoff
    public CompletionStage<Integer> send(SubscriberBody body, AtomicInteger attempts) {
        int attempt = attempts.incrementAndGet();
        return api.deliver(body).handle((response, failure) -> {
            try (MessageIdScope ignored = MessageIdScope.of(body.messageId())) {
                return answer(attempt, response, failure);
            }
        });
    }

    private int answer(int attempt, Response response, Throwable failure) {
        if (failure != null) {
            throw attemptFailed(attempt, "Subscriber not reachable or did not answer in time", failure);
        }
        int status = response.getStatus();
        response.close();
        AttemptOutcome outcome = AttemptOutcome.ofStatus(status);
        if (outcome == AttemptOutcome.RETRY) {
            throw attemptFailed(attempt, "Subscriber answered HTTP " + status, null);
        }
        // An abandoned Attempt is logged once, by the caller, with the outcome of the whole Delivery.
        if (outcome == AttemptOutcome.DELIVERED) {
            LOG.infof("Attempt %d of %d: Subscriber accepted Message (HTTP %d)", attempt, maxAttempts, status);
        }
        return status;
    }

    /** Logs the Attempt only when another one follows: the final failure is logged by the caller. */
    private DeliveryFailedException attemptFailed(int attempt, String reason, Throwable cause) {
        if (attempt < maxAttempts) {
            LOG.warnf(cause, "Could not deliver Message to Subscriber (Attempt %d of %d, timeout %d ms): %s; scheduling retry",
                    attempt, maxAttempts, timeoutMillis, reason);
        }
        return new DeliveryFailedException(reason, cause);
    }
}
