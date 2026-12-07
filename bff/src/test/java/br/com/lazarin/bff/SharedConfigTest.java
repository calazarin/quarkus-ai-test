package br.com.lazarin.bff;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

/**
 * Proves the keys of the shared configuration file reach the service. A misspelled key is
 * ignored silently, so this test fails instead of letting a default take effect.
 */
@QuarkusTest
class SharedConfigTest {

    @Test
    void testProfileKeysAreApplied() {
        var config = ConfigProvider.getConfig();
        assertThat(config.getValue("quarkus.log.console.json.enabled", Boolean.class)).isFalse();
        // Quarkus replaces test-port 0 with the port it bound, so only "not the default" is checkable.
        assertThat(config.getValue("quarkus.http.test-port", Integer.class)).isNotEqualTo(8081);
    }
}
