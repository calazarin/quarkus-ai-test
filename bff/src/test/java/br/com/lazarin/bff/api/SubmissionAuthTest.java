package br.com.lazarin.bff.api;

import static br.com.lazarin.bff.Submissions.PASSWORD;
import static br.com.lazarin.bff.Submissions.USER;
import static br.com.lazarin.bff.Submissions.VALID;
import static br.com.lazarin.bff.Submissions.post;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsStringIgnoringCase;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

/**
 * Spec S4 and ADR-0006: {@code POST /api/messages} needs the submitter's HTTP Basic credentials.
 * Only the Submission API is protected; the health endpoints stay open.
 */
@QuarkusTest
class SubmissionAuthTest {

    @Test
    void rejectsSubmissionWithoutCredentials() {
        given().contentType(ContentType.JSON).body(VALID)
                .when().post("/api/messages")
                .then().statusCode(401)
                .header("WWW-Authenticate", containsStringIgnoringCase("Basic"));
    }

    @Test
    void rejectsWrongPassword() {
        given().auth().preemptive().basic(USER, PASSWORD + "-wrong")
                .contentType(ContentType.JSON).body(VALID)
                .when().post("/api/messages")
                .then().statusCode(401);
    }

    @Test
    void rejectsUnknownUser() {
        given().auth().preemptive().basic("someone", PASSWORD)
                .contentType(ContentType.JSON).body(VALID)
                .when().post("/api/messages")
                .then().statusCode(401);
    }

    @Test
    void acceptsSubmitterWithCorrectPassword() {
        post(VALID).statusCode(202);
    }

    @Test
    void leavesHealthEndpointOpen() {
        given().when().get("/q/health/ready").then().statusCode(200);
    }
}
