package br.com.lazarin.processor.infra;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

/** The channel declares its topology after the application has started; tests that depend on it wait here. */
final class Readiness {

    private Readiness() {
    }

    static void await() {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        int status = status();
        while (status != 200 && System.nanoTime() < deadline) {
            Thread.onSpinWait();
            status = status();
        }
        assertThat(status).as("status of /q/health/ready").isEqualTo(200);
    }

    private static int status() {
        return given().when().get("/q/health/ready").statusCode();
    }
}
