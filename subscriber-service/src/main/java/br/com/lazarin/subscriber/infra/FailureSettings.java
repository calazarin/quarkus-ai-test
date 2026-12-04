package br.com.lazarin.subscriber.infra;

import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Configuration of failure injection (spec S10). Defaults are in
 * {@code application.properties}. A value outside the accepted range stops the
 * service at startup.
 */
// Not @ConfigMapping or custom converters: their build steps load our classes in the
// Gradle daemon's JVM, which may be older than the Java 25 they are compiled for.
@Startup
@ApplicationScoped
public class FailureSettings {

    private final FailMode failMode;
    private final double failRate;
    private final Duration failDelay;

    FailureSettings(
            @ConfigProperty(name = "subscriber.fail-mode") String failMode,
            @ConfigProperty(name = "subscriber.fail-rate") double failRate,
            @ConfigProperty(name = "subscriber.fail-delay") Duration failDelay) {
        // Written so that NaN is rejected too.
        if (!(failRate >= 0 && failRate <= 1)) {
            throw new IllegalArgumentException("subscriber.fail-rate must be between 0.0 and 1.0: " + failRate);
        }
        if (failDelay.isNegative()) {
            throw new IllegalArgumentException("subscriber.fail-delay cannot be negative: " + failDelay);
        }
        this.failMode = FailMode.configuredAs(failMode);
        this.failRate = failRate;
        this.failDelay = failDelay;
    }

    // Read through methods, never fields: callers hold a CDI proxy.
    FailMode failMode() {
        return failMode;
    }

    /** The probability, from 0.0 to 1.0, that a Delivery is affected. */
    double failRate() {
        return failRate;
    }

    /** How long {@link FailMode#TIMEOUT} holds a Delivery before accepting it. */
    Duration failDelay() {
        return failDelay;
    }
}
