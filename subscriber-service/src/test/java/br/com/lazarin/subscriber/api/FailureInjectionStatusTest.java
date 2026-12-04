package br.com.lazarin.subscriber.api;

import static br.com.lazarin.subscriber.api.MessageResourceTest.VALID;
import static br.com.lazarin.subscriber.api.MessageResourceTest.deliver;
import static br.com.lazarin.subscriber.api.MessageResourceTest.withMessageId;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.lazarin.subscriber.CapturedLog;
import br.com.lazarin.subscriber.infra.CloudEventLogger;
import br.com.lazarin.subscriber.infra.FailureInjection;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Spec S10: a fail mode that answers an error status instead of accepting the Delivery. */
abstract class FailureInjectionStatusTest {

    private final int injectedStatus;
    private CapturedLog log;

    // Not a field initializer: Quarkus constructs a second, discarded instance whose capture nobody would close.
    @BeforeEach
    void startCapturing() {
        log = CapturedLog.start();
    }

    @AfterEach
    void stopCapturing() {
        log.close();
    }

    FailureInjectionStatusTest(int injectedStatus) {
        this.injectedStatus = injectedStatus;
    }

    @Test
    void answersTheInjectedStatusWithoutLoggingACloudEvent() {
        deliver(VALID).then().statusCode(injectedStatus);

        assertThat(log.from(CloudEventLogger.class)).isEmpty();
    }

    @Test
    void warnsOnceWithMessageId() {
        String messageId = UUID.randomUUID().toString();

        deliver(withMessageId(messageId)).then().statusCode(injectedStatus);

        assertThat(log.from(FailureInjection.class)).singleElement().satisfies(line -> {
            assertThat(line.getLevel().getName()).isEqualTo("WARN");
            assertThat(line.getMdc("messageId")).isEqualTo(messageId);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{not json", "", "null"})
    void leavesUnusableBodiesAlone(String body) {
        deliver(body).then().statusCode(400);

        assertThat(log.from(FailureInjection.class)).isEmpty();
    }
}
