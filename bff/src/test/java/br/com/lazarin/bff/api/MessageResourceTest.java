package br.com.lazarin.bff.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Spec S4: {@code POST /api/messages} answers 202 or 400 with field errors. */
@QuarkusTest
class MessageResourceTest {

    private static final String VALID = """
            {"source":"(11) 99999-8888","destination":"21988887777",
             "originalText":"Olá","translatedText":"Hello"}""";

    private static final String UUID_V4 =
            "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";

    private static ValidatableResponse post(String body) {
        return given().contentType(ContentType.JSON).body(body)
                .when().post("/api/messages")
                .then();
    }

    @Test
    void acceptsValidSubmissionWithItsMessageId() {
        post(VALID).statusCode(202).body("messageId", matchesPattern(UUID_V4));
    }

    @Test
    void acceptsSubmissionWithoutTranslatedText() {
        post(VALID.replace(",\"translatedText\":\"Hello\"", "")).statusCode(202);
    }

    @Test
    void ignoresUnknownFields() {
        post(VALID.replace("\"originalText\"", "\"extra\":{\"a\":1},\"originalText\"")).statusCode(202);
    }

    @Test
    void ignoresClientSuppliedMessageId() {
        String supplied = "3f2b8c1e-0000-4000-8000-000000000001";
        post(VALID.replace("{\"source\"", "{\"messageId\":\"" + supplied + "\",\"source\""))
                .statusCode(202)
                .body("messageId", not(supplied));
    }

    static Stream<Arguments> brokenRules() {
        return Stream.of(
                Arguments.of("source", VALID.replace("(11) 99999-8888", "(11) 3333-4444")),
                Arguments.of("source", VALID.replace("\"source\"", "\"other\"")),
                Arguments.of("destination", VALID.replace("21988887777", "20988887777")),
                Arguments.of("destination", VALID.replace("\"destination\"", "\"other\"")),
                Arguments.of("originalText", VALID.replace("\"Olá\"", "\"  \"")),
                Arguments.of("originalText", VALID.replace("\"Olá\"", "null")),
                Arguments.of("originalText", VALID.replace("Olá", "x".repeat(1001))),
                Arguments.of("translatedText", VALID.replace("Hello", "x".repeat(1001))));
    }

    @ParameterizedTest
    @MethodSource("brokenRules")
    void rejectsBrokenRuleNamingTheField(String field, String body) {
        post(body)
                .statusCode(400)
                .contentType(ContentType.JSON)
                .body("errors.field", contains(field))
                .body("errors[0].message", notNullValue());
    }

    @Test
    void reportsOneEntryPerInvalidField() {
        post("{}")
                .statusCode(400)
                .body("errors.field", contains("source", "destination", "originalText"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{not json",
            "{\"source\":\"11999998888\"",
            "",
            "null",
            "[]",
            "\"text\"",
            "{\"source\":{}}",
            "{\"originalText\":[\"a\"]}"})
    void rejectsUnreadableBody(String body) {
        post(body)
                .statusCode(400)
                .contentType(ContentType.JSON)
                .body("errors.field", contains("body"))
                .body("errors[0].message", notNullValue());
    }

    @ParameterizedTest
    @ValueSource(strings = {" garbage{{", "{}", "]"})
    void rejectsContentAfterTheObject(String trailing) {
        post(VALID + trailing)
                .statusCode(400)
                .body("errors.field", contains("body"));
    }

    @Test
    void rejectsUndecodableBytes() {
        // Looks like UTF-32 to Jackson, then holds an impossible code point.
        byte[] bytes = {0, 0, 0, '{', -1, -1, -1, -1};
        given().contentType(ContentType.JSON).body(bytes)
                .when().post("/api/messages")
                .then().statusCode(400)
                .body("errors.field", contains("body"));
    }

    @Test
    void keepsFrameworkStatusForOtherContentTypes() {
        given().contentType(ContentType.TEXT).body(VALID)
                .when().post("/api/messages")
                .then().statusCode(415);
    }

    @Test
    void keepsFrameworkStatusForOtherMethods() {
        given().when().delete("/api/messages").then().statusCode(405);
    }
}
