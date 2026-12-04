package br.com.lazarin.bff;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import java.util.List;

/** Submissions as a client of the BFF sends them. */
public final class Submissions {

    /** A request body that satisfies specs S2 and S3, with both texts. */
    public static final String VALID = """
            {"source":"(11) 99999-8888","destination":"21988887777",
             "originalText":"Olá","translatedText":"Hello"}""";

    /** What of {@link #VALID} must never show in a log: both numbers, as typed or normalized, and both texts. */
    static final List<String> PRIVATE_VALUES =
            List.of("99999-8888", "999998888", "988887777", "Olá", "Hello");

    private Submissions() {
    }

    public static ValidatableResponse post(String body) {
        return given().contentType(ContentType.JSON).body(body)
                .when().post("/api/messages")
                .then();
    }

    /** Posts a body that must be accepted and returns its Message ID. */
    public static String accepted(String body) {
        return post(body).statusCode(202).extract().path("messageId");
    }
}
