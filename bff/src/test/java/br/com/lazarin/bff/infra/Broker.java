package br.com.lazarin.bff.infra;

import static org.assertj.core.api.Assertions.assertThat;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.GetResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;

/**
 * A test's own connection to the Dev Services RabbitMQ: it reads what the BFF
 * published, as the consumer side would, and can make the broker refuse the
 * BFF's publishes.
 */
final class Broker implements AutoCloseable {

    private static final String EXCHANGE = "messages";
    private static final String ROUTING_KEY = "message.submitted";

    private final Connection connection;
    final Channel channel;

    Broker() throws IOException, TimeoutException {
        Config config = ConfigProvider.getConfig();
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(config.getValue("rabbitmq-host", String.class));
        factory.setPort(config.getValue("rabbitmq-port", Integer.class));
        factory.setUsername(config.getValue("rabbitmq-username", String.class));
        factory.setPassword(config.getValue("rabbitmq-password", String.class));
        connection = factory.newConnection();
        channel = connection.createChannel();
    }

    /** The next message of the queue, waiting briefly for it (fails if none comes); unacknowledged. */
    GetResponse take(String queue) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        GetResponse response = channel.basicGet(queue, false);
        while (response == null && System.nanoTime() < deadline) {
            Thread.sleep(50);
            response = channel.basicGet(queue, false);
        }
        assertThat(response).as("a message on %s", queue).isNotNull();
        return response;
    }

    /**
     * Makes the broker nack the BFF's publishes until the returned handle is
     * closed: a bound queue of length 0 that rejects publishes is full from the
     * start. Closing deletes that queue.
     */
    AutoCloseable refusePublishes() throws IOException {
        String full = channel.queueDeclare("", false, true, true,
                Map.of("x-max-length", 0, "x-overflow", "reject-publish")).getQueue();
        channel.queueBind(full, EXCHANGE, ROUTING_KEY);
        return () -> channel.queueDelete(full);
    }

    @Override
    public void close() throws IOException, TimeoutException {
        connection.close();
    }
}
