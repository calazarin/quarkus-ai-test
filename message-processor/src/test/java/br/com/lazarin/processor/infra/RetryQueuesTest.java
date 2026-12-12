package br.com.lazarin.processor.infra;

import io.quarkus.test.junit.QuarkusTest;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Spec S6 and ADR-0005: the Processor declares one retry queue per base delay
 * (1, 2 and 4 seconds with the default backoff) at start-up, before it consumes.
 * The queues' dead-letter and time-to-live arguments are checked by the
 * Delivery tests, which watch the copies come back.
 */
@QuarkusTest
class RetryQueuesTest {

    @Test
    void declaresTheRetryQueuesBeforeConsuming() throws Exception {
        Readiness.await();
        try (Broker broker = new Broker()) {
            for (String queue : List.of(
                    "message-processor.retry-1000",
                    "message-processor.retry-2000",
                    "message-processor.retry-4000")) {
                // A passive declare fails the channel when the queue is missing.
                broker.channel.queueDeclarePassive(queue);
            }
        }
    }
}
