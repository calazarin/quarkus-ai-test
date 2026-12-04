package br.com.lazarin.subscriber.api;

import static io.restassured.RestAssured.given;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Spec S8: {@code POST /api/messages} answers 202 or 400. */
@QuarkusTest
class MessageResourceTest {

    static final String VALID = """
            {"messageId":"3f2b8c1e-0000-4000-8000-000000000001",
             "source":"+5511999998888","destination":"+5521988887777",
             "originalText":"Olá","translatedText":"Hello",
             "submittedAt":"2026-12-01T12:00:00Z"}""";

    static RequestSpecification json(String body) {
        return given().contentType(ContentType.JSON).body(body);
    }

    /** {@link #VALID} under another {@code messageId}. */
    static String withMessageId(String messageId) {
        return VALID.replace("3f2b8c1e-0000-4000-8000-000000000001", messageId);
    }

    static Response deliver(String body) {
        return json(body).when().post("/api/messages");
    }

    @Test
    void acceptsCompleteMessage() {
        deliver(VALID).then().statusCode(202);
    }

    @Test
    void acceptsMessageWithoutTranslatedText() {
        deliver(VALID.replace("\"translatedText\":\"Hello\",", ""))
                .then().statusCode(202);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"\"", "\"  \"", "null"})
    void acceptsBlankAndNullTranslatedText(String translated) {
        deliver(VALID.replace("\"Hello\"", translated))
                .then().statusCode(202);
    }

    @Test
    void ignoresUnknownFields() {
        deliver(VALID.replace("\"originalText\"", "\"extra\":1,\"originalText\""))
                .then().statusCode(202);
    }

    @Test
    void acceptsDuplicates() {
        deliver(VALID).then().statusCode(202);
        deliver(VALID).then().statusCode(202);
    }

    static Stream<String> badBodies() {
        return Stream.of(
                "{not json",
                "",
                "[]",
                "{}",
                VALID.replace("\"messageId\"", "\"other\""),
                VALID.replace("\"source\"", "\"other\""),
                VALID.replace("\"destination\"", "\"other\""),
                VALID.replace("\"originalText\"", "\"other\""),
                VALID.replace("\"submittedAt\"", "\"other\""),
                VALID.replace("\"originalText\":\"Olá\"", "\"originalText\":\"  \""),
                VALID.replace("2026-12-01T12:00:00Z", "yesterday"));
    }

    @ParameterizedTest
    @MethodSource("badBodies")
    void rejectsUnusableBody(String body) {
        deliver(body).then().statusCode(400);
    }
}
