package br.com.lazarin.subscriber.infra;

import java.util.Arrays;
import java.util.stream.Collectors;
import org.eclipse.microprofile.config.spi.Converter;

/** The kinds of failure the Subscriber can inject (spec S10). */
public enum FailMode {
    NONE("none"),
    CLIENT_ERROR("4xx"),
    SERVER_ERROR("5xx"),
    TIMEOUT("timeout");

    private final String configured;

    FailMode(String configured) {
        this.configured = configured;
    }

    /** Reads the spelling used in configuration, which is not a legal Java name. */
    public static class FromConfig implements Converter<FailMode> {
        @Override
        public FailMode convert(String value) {
            return Arrays.stream(values())
                    .filter(mode -> mode.configured.equals(value))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown fail mode '" + value + "'; expected one of "
                            + Arrays.stream(values()).map(mode -> mode.configured).collect(Collectors.joining(", "))));
        }
    }
}
