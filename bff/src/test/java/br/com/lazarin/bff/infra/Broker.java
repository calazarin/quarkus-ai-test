package br.com.lazarin.bff.infra;

import static org.assertj.core.api.Assertions.assertThat;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.GetResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;

/** A test's own connection to the Dev Services RabbitMQ, standing in for the consumer side. */
final class Broker implements AutoCloseable {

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

    @Override
    public void close() throws IOException, TimeoutException {
        connection.close();
    }
}
