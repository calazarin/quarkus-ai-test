package br.com.lazarin.processor.infra;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;

import com.rabbitmq.client.DefaultConsumer;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.health.HealthCheckResponse.Status;
import org.junit.jupiter.api.Test;

/** Spec S14: the Processor is ready only once its queue exists and is being consumed. */
@QuarkusTest
class QueueReadinessTest {

    @Inject
    @ConfigProperty(name = "rabbitmq-host")
    String host;

    @Inject
    @ConfigProperty(name = "rabbitmq-port")
    int port;

    @Inject
    @ConfigProperty(name = "rabbitmq-username")
    String username;

    @Inject
    @ConfigProperty(name = "rabbitmq-password")
    String password;

    @Test
    void isPartOfTheServiceReadiness() {
        Readiness.await();

        given().when().get("/q/health/ready")
                .then().body("checks.name", hasItem("message queue consumed"))
                .body("status", is("UP"));
    }

    @Test
    void isDownUntilTheQueueHasAConsumerAndThenStaysUp() throws Exception {
        QueueReadiness readiness = new QueueReadiness("readiness.queue", host, port, username, password);
        try (Broker broker = new Broker()) {
            assertThat(readiness.call().getStatus()).isEqualTo(Status.DOWN);

            broker.channel.queueDeclare("readiness.queue", false, false, true, null);
            assertThat(readiness.call().getStatus()).isEqualTo(Status.DOWN);

            String consumer = broker.channel.basicConsume("readiness.queue", new DefaultConsumer(broker.channel));
            assertThat(readiness.call().getStatus()).isEqualTo(Status.UP);

            // A start-up gate: afterwards the connector's own check watches the connection.
            broker.channel.basicCancel(consumer);
            assertThat(readiness.call().getStatus()).isEqualTo(Status.UP);
        }
    }
}
