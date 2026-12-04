package br.com.lazarin.processor.infra;

import static br.com.lazarin.processor.infra.Bodies.MESSAGE_ID;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Design §3: the Processor declares the topology itself, as it must outside dev
 * and test. Names other than the ones Dev Services pre-declare stand in for a
 * bare broker.
 */
@QuarkusTest
@TestProfile(TopologyTest.OtherNames.class)
class TopologyTest {

    public static class OtherNames implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            String channel = "mp.messaging.incoming.messages-in.";
            return Map.of(
                    channel + "exchange.name", "declared.messages",
                    channel + "queue.name", "declared.queue",
                    channel + "dead-letter-exchange", "declared.dlx",
                    channel + "dead-letter-queue-name", "declared.dlq");
        }
    }

    @Test
    void declaresExchangeQueueAndDeadLettering() throws Exception {
        Readiness.await();
        try (Broker broker = new Broker()) {
            broker.publish("declared.messages", MESSAGE_ID, "not json");

            broker.take("declared.dlq");
        }
    }
}
