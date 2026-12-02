package br.com.lazarin.bff;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/**
 * Proves the build baseline (roadmap M0.1): a Quarkus application built by the
 * shared convention plugin (Java 25 toolchain) boots and answers HTTP.
 */
@QuarkusTest
class BootstrapTest {

    @Test
    void livenessIsUp() {
        given()
                .when().get("/q/health/live")
                .then().statusCode(200)
                .body("status", is("UP"));
    }
}
