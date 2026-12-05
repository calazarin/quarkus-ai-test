package br.com.lazarin.processor.infra;

import static io.restassured.RestAssured.given;

/** The channel declares its topology after the application has started; tests that depend on it wait here. */
final class Readiness {

    private Readiness() {
    }

    static void await() {
        Await.until("/q/health/ready answers 200",
                () -> given().when().get("/q/health/ready").statusCode() == 200);
    }
}
