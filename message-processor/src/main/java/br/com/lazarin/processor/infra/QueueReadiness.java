package br.com.lazarin.processor.infra;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.ShutdownSignalException;
import jakarta.enterprise.context.ApplicationScoped;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.Readiness;
import org.jboss.logging.Logger;

/**
 * Keeps the Processor unready until its queue exists and has a consumer. What
 * the BFF publishes before that is confirmed by the broker and dropped, and the
 * connector's own readiness only says that it is connected. The channel
 * consumes only after declaring the whole topology, so a consumer implies the
 * bindings too.
 *
 * <p>A start-up gate: once passed it stays up without asking the broker again,
 * and the connector's check keeps watching the connection.
 */
@Readiness
@ApplicationScoped
public class QueueReadiness implements HealthCheck {

    private static final String NAME = "message queue consumed";
    private static final int TIMEOUT_MILLIS = 2000;

    private static final Logger LOG = Logger.getLogger(QueueReadiness.class);

    private final String queue;
    private final String brokerAddress;
    private final ConnectionFactory broker = new ConnectionFactory();
    private volatile boolean consumed;

    // The connection settings, and their defaults, are those the connector reads.
    QueueReadiness(
            @ConfigProperty(name = "mp.messaging.incoming.messages-in.queue.name") String queue,
            @ConfigProperty(name = "rabbitmq-host", defaultValue = "localhost") String host,
            @ConfigProperty(name = "rabbitmq-port", defaultValue = "5672") int port,
            @ConfigProperty(name = "rabbitmq-username", defaultValue = "guest") String username,
            @ConfigProperty(name = "rabbitmq-password", defaultValue = "guest") String password) {
        this.queue = queue;
        this.brokerAddress = host + ":" + port;
        broker.setHost(host);
        broker.setPort(port);
        broker.setUsername(username);
        broker.setPassword(password);
        broker.setConnectionTimeout(TIMEOUT_MILLIS);
        broker.setHandshakeTimeout(TIMEOUT_MILLIS);
        broker.setChannelRpcTimeout(TIMEOUT_MILLIS);
        broker.setAutomaticRecoveryEnabled(false);
    }

    @Override
    public HealthCheckResponse call() {
        consumed = consumed || hasConsumer();
        return HealthCheckResponse.named(NAME).status(consumed).build();
    }

    private boolean hasConsumer() {
        try (Connection connection = broker.newConnection("queue-readiness");
                Channel channel = connection.createChannel()) {
            return channel.queueDeclarePassive(queue).getConsumerCount() > 0;
        } catch (IOException | TimeoutException unreachable) {
            LOG.warnf(unreachable, "Not ready: broker %s unreachable, queue %s not checked", brokerAddress, queue);
            return false;
        } catch (ShutdownSignalException missing) {
            // A missing queue closes the channel; topology is declared by the channel once it starts.
            LOG.warnf(missing, "Not ready: queue %s not declared on broker %s yet", queue, brokerAddress);
            return false;
        }
    }
}
