package br.com.lazarin.processor.infra;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.interceptor.Interceptor;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Declares the retry topology at start-up (spec S6, ADR-0005): the retry
 * exchange, and one queue with its binding for each base delay of
 * {@link RetrySchedule}. Each queue holds its copies until their time-to-live
 * runs out, then dead-letters them back to the messages exchange with the
 * routing key of the Processor's own queue.
 *
 * <p>Declared before any Message is consumed. A copy published to an exchange
 * with no queue bound is confirmed by the broker and then lost, so the Processor
 * does not start if the topology is refused. The queue names carry the delay,
 * so a change of backoff declares new queues and leaves the old ones alone.
 */
@ApplicationScoped
final class RetryTopology {

    private static final Logger LOG = Logger.getLogger(RetryTopology.class);

    private final RetrySchedule schedule;
    private final String exchange;
    private final String returnExchange;
    private final String returnRoutingKey;
    private final ConnectionFactory broker = new ConnectionFactory();

    // The connection settings, and their defaults, are those the connector reads.
    RetryTopology(
            RetrySchedule schedule,
            @ConfigProperty(name = "processor.retry.exchange") String exchange,
            @ConfigProperty(name = "mp.messaging.incoming.messages-in.exchange.name") String returnExchange,
            @ConfigProperty(name = "mp.messaging.incoming.messages-in.routing-keys") String returnRoutingKey,
            @ConfigProperty(name = "rabbitmq-host", defaultValue = "localhost") String host,
            @ConfigProperty(name = "rabbitmq-port", defaultValue = "5672") int port,
            @ConfigProperty(name = "rabbitmq-username", defaultValue = "guest") String username,
            @ConfigProperty(name = "rabbitmq-password", defaultValue = "guest") String password,
            @ConfigProperty(name = "rabbitmq-virtual-host", defaultValue = "/") String virtualHost) {
        this.schedule = schedule;
        this.exchange = exchange;
        this.returnExchange = returnExchange;
        this.returnRoutingKey = returnRoutingKey;
        broker.setHost(host);
        broker.setPort(port);
        broker.setUsername(username);
        broker.setPassword(password);
        broker.setVirtualHost(virtualHost);
    }

    /**
     * Declares the exchange, the queues and their bindings.
     *
     * @throws IllegalStateException if the broker does not accept the topology
     *         or cannot be reached, which stops the Processor from starting
     */
    void declare(@Observes @Priority(Interceptor.Priority.PLATFORM_BEFORE) StartupEvent started) {
        try (Connection connection = broker.newConnection(); Channel channel = connection.createChannel()) {
            channel.exchangeDeclare(exchange, "direct", true);
            for (int attempt = 1; schedule.retryAfter(attempt); attempt++) {
                String queue = schedule.queueAfter(attempt);
                channel.queueDeclare(queue, true, false, false, Map.of(
                        "x-dead-letter-exchange", returnExchange,
                        "x-dead-letter-routing-key", returnRoutingKey));
                channel.queueBind(queue, exchange, queue);
            }
        } catch (IOException | TimeoutException failure) {
            LOG.errorf(failure, "Could not declare retry queues on exchange %s; the Processor does not start", exchange);
            throw new IllegalStateException("Could not declare retry queues on " + exchange, failure);
        }
    }
}
