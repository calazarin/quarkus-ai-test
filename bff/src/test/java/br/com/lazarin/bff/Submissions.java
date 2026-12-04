package br.com.lazarin.bff;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

/** Submissions as a client of the BFF sends them. */
public final class Submissions {

    /** A request body that satisfies specs S2 and S3, with both texts. */
    public static final String VALID = """
            {"source":"(11) 99999-8888","destination":"21988887777",
             "originalText":"Olá","translatedText":"Hello"}""";

    private Submissions() {
    }

    public static ValidatableResponse post(String body) {
        return given().contentType(ContentType.JSON).body(body)
                .when().post("/api/messages")
                .then();
    }
}
