package br.com.lazarin.processor.infra;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.GetResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;

/** A test's own connection to the Dev Services RabbitMQ, standing in for the BFF and for whoever inspects the DLQ. */
final class Broker implements AutoCloseable {

    static final String DEAD_LETTERS = "messages.dlq";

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

    /** Publishes with the routing key and properties the BFF uses (spec S5). */
    void publish(String exchange, String messageId, String body) throws IOException {
        AMQP.BasicProperties properties = new AMQP.BasicProperties.Builder()
                .contentType("application/json")
                .deliveryMode(2)
                .messageId(messageId)
                .build();
        channel.basicPublish(exchange, "message.submitted", properties, body.getBytes(StandardCharsets.UTF_8));
    }

    /** The next message of the queue, waiting briefly for it (fails if none comes); acknowledged. */
    GetResponse take(String queue) {
        AtomicReference<GetResponse> taken = new AtomicReference<>();
        Await.until("a message on " + queue, () -> {
            try {
                taken.set(channel.basicGet(queue, true));
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            return taken.get() != null;
        });
        return taken.get();
    }

    @Override
    public void close() throws IOException, TimeoutException {
        connection.close();
    }
}
