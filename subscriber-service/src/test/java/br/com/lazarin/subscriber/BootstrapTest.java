package br.com.lazarin.subscriber;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/**
 * Proves the service baseline: the application built by the shared
 * convention plugin boots and reports itself live.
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
