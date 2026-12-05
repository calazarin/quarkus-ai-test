package br.com.lazarin.processor.infra;

import br.com.lazarin.processor.domain.AttemptOutcome;
import br.com.lazarin.processor.domain.Message;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Delivers a Message to the Subscriber (spec S6). Hides the HTTP call, the
 * timeout, the retries and the classification of answers.
 *
 * <p>The stage never completes exceptionally. An abandoned Delivery is an
 * outcome that carries its failure, so the caller decides how to record it and
 * how to settle the broker message. The stage completes on the thread that
 * receives the last answer, so callers must not block on it.
 */
@ApplicationScoped
public class SubscriberClient {

    private final SubscriberTransport transport;

    SubscriberClient(SubscriberTransport transport) {
        this.transport = transport;
    }

    /**
     * Delivers the Message, with as many Attempts as the transport allows.
     * Completes with {@link DeliveryOutcome#delivered} on a 2xx answer; with an
     * abandoned outcome on a 4xx answer (one Attempt, no retry), or once the
     * retries are used up.
     */
    public CompletionStage<DeliveryOutcome> deliver(Message message) {
        AtomicInteger attempts = new AtomicInteger();
        return transport.send(SubscriberBody.of(message), attempts).handle((status, failure) -> {
            if (failure != null) {
                return DeliveryOutcome.abandoned(attempts.get(), failureOf(failure));
            }
            if (AttemptOutcome.ofStatus(status) == AttemptOutcome.DELIVERED) {
                return DeliveryOutcome.delivered(attempts.get());
            }
            return DeliveryOutcome.abandoned(attempts.get(),
                    new DeliveryFailedException("Subscriber answered HTTP " + status, null));
        });
    }

    /** The failure as the Delivery reports it: never a raw exception with text of its own. */
    private static DeliveryFailedException failureOf(Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null
                ? failure.getCause()
                : failure;
        return cause instanceof DeliveryFailedException delivery
                ? delivery
                : new DeliveryFailedException("Delivery failed unexpectedly (" + cause.getClass().getSimpleName() + ")", cause);
    }
}
