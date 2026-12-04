package br.com.lazarin.subscriber.infra;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithConverter;
import java.time.Duration;
import org.eclipse.microprofile.config.spi.Converter;

/**
 * Configuration of failure injection (spec S10). Defaults are in
 * {@code application.properties}. A value outside the accepted range stops the
 * service at startup.
 */
@ConfigMapping(prefix = "subscriber")
public interface FailureSettings {

    @WithConverter(FailMode.FromConfig.class)
    FailMode failMode();

    /** The probability, from 0.0 to 1.0, that a Delivery is affected. */
    @WithConverter(Probability.class)
    Double failRate();

    /** How long {@link FailMode#TIMEOUT} holds a Delivery before accepting it. */
    Duration failDelay();

    class Probability implements Converter<Double> {
        @Override
        public Double convert(String value) {
            double probability = Double.parseDouble(value);
            // Written so that NaN is rejected too.
            if (!(probability >= 0 && probability <= 1)) {
                throw new IllegalArgumentException("Not a probability between 0.0 and 1.0: " + value);
            }
            return probability;
        }
    }
}
