package br.com.lazarin.bff;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/** Submissions as a client of the BFF sends them. */
public final class Submissions {

    /** A request body that satisfies specs S2 and S3, with both texts. */
    public static final String VALID = """
            {"source":"(11) 99999-8888","destination":"21988887777",
             "originalText":"Olá","translatedText":"Hello"}""";

    /**
     * What of {@link #VALID} must never show in a log: every form of both
     * numbers (see {@link #numberForms}) and both texts.
     */
    public static final List<String> PRIVATE_VALUES = Stream.of(
                    numberForms("11999998888", "21988887777"),
                    List.of("Olá", "Hello"))
            .flatMap(List::stream)
            .toList();

    private Submissions() {
    }

    /**
     * Every form the given Brazilian mobile numbers (11 digits: DDD, 9, 8 digits)
     * take in a request. A masked number keeps only {@code +55}, the DDD and the
     * last four digits, so none of these may appear in a log.
     */
    public static List<String> numberForms(String... nationals) {
        return Arrays.stream(nationals).flatMap(national -> {
            String ddd = national.substring(0, 2);
            String head = national.substring(2, 7);
            String tail = national.substring(7);
            return Stream.of(
                    national,
                    "+55" + national,
                    "55" + national,
                    "(" + ddd + ") " + head + "-" + tail,
                    "(" + ddd + ")" + head + "-" + tail,
                    ddd + " " + head + "-" + tail,
                    ddd + " " + head + tail,
                    head + "-" + tail,
                    head + tail,
                    "+55 " + ddd + " " + head + "-" + tail,
                    "+55(" + ddd + ") " + head + "-" + tail);
        }).toList();
    }

    /** The submitter login of the test profile (application.properties, ADR-0006). */
    public static final String USER = "submitter";
    public static final String PASSWORD = "submitter";

    /** Posts a body as the authenticated submitter of the test profile. */
    public static ValidatableResponse post(String body) {
        return given().auth().preemptive().basic(USER, PASSWORD)
                .contentType(ContentType.JSON).body(body)
                .when().post("/api/messages")
                .then();
    }

    /** Posts a body that must be accepted and returns its Message ID. */
    public static String accepted(String body) {
        return post(body).statusCode(202).extract().path("messageId");
    }
}
