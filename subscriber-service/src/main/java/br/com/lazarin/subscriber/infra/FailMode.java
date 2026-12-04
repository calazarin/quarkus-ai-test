package br.com.lazarin.subscriber.infra;

import java.util.Arrays;
import java.util.stream.Collectors;

/** The kinds of failure the Subscriber can inject (spec S10). */
enum FailMode {
    NONE("none"),
    CLIENT_ERROR("4xx"),
    SERVER_ERROR("5xx"),
    TIMEOUT("timeout");

    private final String configured;

    FailMode(String configured) {
        this.configured = configured;
    }

    /** The mode with this configuration spelling, which is not a legal Java name. */
    static FailMode configuredAs(String value) {
        return Arrays.stream(values())
                .filter(mode -> mode.configured.equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown subscriber.fail-mode '" + value
                        + "'; expected one of "
                        + Arrays.stream(values()).map(mode -> mode.configured).collect(Collectors.joining(", "))));
    }
}
