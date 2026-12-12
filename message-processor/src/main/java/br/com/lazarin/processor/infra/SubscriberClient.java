package br.com.lazarin.processor.infra;

import br.com.lazarin.processor.domain.AttemptOutcome;
import br.com.lazarin.processor.domain.Message;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.Response;
import java.util.concurrent.CompletionStage;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

/**
 * Makes one Attempt at Delivery to the Subscriber (spec S6). Hides the HTTP
 * call, its timeout and the classification of the answer. Retrying is not its
 * job: the caller schedules the next Attempt through {@link RetryQueues}.
 *
 * <p>The stage never completes exceptionally. Every answer, timeout and
 * connection error is an {@link AttemptResult}. The stage completes on the
 * thread that receives the answer, so callers must not block on it.
 */
@ApplicationScoped
public class SubscriberClient {

    private static final Logger LOG = Logger.getLogger(SubscriberClient.class);

    private final SubscriberApi api;
    private final RetrySchedule schedule;
    private final long timeoutMillis;

    SubscriberClient(
            @RestClient SubscriberApi api,
            RetrySchedule schedule,
            @ConfigProperty(name = "processor.delivery.timeout") long timeoutMillis) {
        this.api = api;
        this.schedule = schedule;
        this.timeoutMillis = timeoutMillis;
    }

    /**
     * Makes Attempt number {@code attempt} of the Delivery of {@code message}.
     * Completes with {@link AttemptOutcome#DELIVERED} on a 2xx answer, with
     * {@link AttemptOutcome#RETRY} on a 5xx answer, a timeout or a connection
     * error, and with {@link AttemptOutcome#ABANDON} on any other answer.
     */
    public CompletionStage<AttemptResult> attempt(Message message, int attempt) {
        return api.deliver(SubscriberBody.of(message)).handle((response, failure) -> {
            try (MessageIdScope ignored = MessageIdScope.of(message.messageId().toString())) {
                return classify(attempt, response, failure);
            }
        });
    }

    private AttemptResult classify(int attempt, Response response, Throwable failure) {
        if (failure != null) {
            return new AttemptResult(AttemptOutcome.RETRY, new DeliveryFailedException(
                    "Subscriber not reachable, did not answer within " + timeoutMillis + " ms, or the request failed", failure));
        }
        int status = response.getStatus();
        response.close();
        AttemptOutcome outcome = AttemptOutcome.ofStatus(status);
        if (outcome == AttemptOutcome.DELIVERED) {
            LOG.infof("Attempt %d of %d: Subscriber accepted Message (HTTP %d)", attempt, schedule.maxAttempts(), status);
            return AttemptResult.success();
        }
        // The caller logs an abandoned Delivery once, with the outcome of the whole Delivery.
        return new AttemptResult(outcome, new DeliveryFailedException("Subscriber answered HTTP " + status, null));
    }
}
