package br.com.lazarin.bff.infra;

import static br.com.lazarin.bff.Submissions.numberForms;
import static br.com.lazarin.bff.Submissions.post;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.lazarin.bff.CapturedLog;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.Test;

/**
 * AC-9 and spec S11: no raw phone number reaches a log line, on every path
 * the BFF logs: accepted, confirmed, each rejection, an unreadable body and a
 * publish the broker refuses. Debug logging is on for every logger, so a
 * library that prints the body at debug level is caught as well.
 *
 * <p>Each step sends its own numbers and texts and checks every form they can
 * take in a request, not only the normalized one.
 */
@QuarkusTest
@TestProfile(PiiLeakTest.DebugLogging.class)
class PiiLeakTest {

    /**
     * DEBUG everywhere except the test's own HTTP client, which logs every
     * request body at DEBUG. That is the test's traffic, not the BFF's output.
     */
    public static class DebugLogging implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.log.level", "DEBUG",
                    "quarkus.log.category.\"org.apache.http\".level", "INFO");
        }
    }

    @Test
    void logsNoRawPhoneOrTextOnAnyPath() throws Exception {
        List<String> secrets = new ArrayList<>();
        try (CapturedLog log = CapturedLog.start()) {
            // Accepted and confirmed, with translated text.
            secrets.addAll(numberForms("11999998888", "21988887777"));
            secrets.add("Segredo-Um");
            secrets.add("Segredo-Dois");
            post("""
                    {"source":"(11) 99999-8888","destination":"21 98888-7777",
                     "originalText":"Segredo-Um","translatedText":"Segredo-Dois"}""")
                    .statusCode(202);

            // Accepted without translated text.
            secrets.addAll(numberForms("31977776666", "41966665555"));
            secrets.add("Segredo-Tres");
            post("""
                    {"source":"+55 31 97777-6666","destination":"5541966665555",
                     "originalText":"Segredo-Tres"}""")
                    .statusCode(202);

            // Rejected: invalid source (DDD 10), the valid destination beside it.
            secrets.addAll(numberForms("10999998888"));
            secrets.add("Segredo-Quatro");
            post("""
                    {"source":"(10) 99999-8888","destination":"21988887777",
                     "originalText":"Segredo-Quatro"}""")
                    .statusCode(400);

            // Rejected: invalid destination (a landline), the valid source beside it.
            // A landline is 10 digits, so numberForms does not apply: list its forms by hand.
            secrets.addAll(List.of("1133334444", "(11) 3333-4444", "11 3333-4444"));
            secrets.addAll(numberForms("11977775555"));
            secrets.add("Segredo-Cinco");
            post("""
                    {"source":"11977775555","destination":"1133334444",
                     "originalText":"Segredo-Cinco"}""")
                    .statusCode(400);

            // Rejected: blank original text.
            secrets.addAll(numberForms("11988886666"));
            secrets.add("Segredo-Seis");
            post("""
                    {"source":"11988886666","destination":"11988887777",
                     "originalText":"   ","translatedText":"Segredo-Seis"}""")
                    .statusCode(400);

            // Rejected: original text over the limit.
            secrets.add("Segredo-Sete");
            post("""
                    {"source":"11988886666","destination":"11988887777","originalText":"Segredo-Sete%s"}"""
                    .formatted("x".repeat(1000)))
                    .statusCode(400);

            // Unreadable body: truncated JSON, then an array where a field must hold a string.
            secrets.addAll(numberForms("11966664444", "11955554444"));
            secrets.add("Segredo-Oito");
            post("{\"source\":\"(11) 96666-4444\",\"originalText\":\"Segredo-Oito\"").statusCode(400);
            // A malformed token that holds a number: the parser's message may quote it.
            secrets.add("Segredo-Dez");
            post("{\"source\":tru11999998888,\"destination\":\"11988887777\",\"originalText\":\"Segredo-Dez\"}")
                    .statusCode(400);
            post("""
                    {"source":["(11) 96666-4444"],"destination":"11955554444","originalText":"Segredo-Oito"}""")
                    .statusCode(400);

            // Publish refused by the broker: the Message is nacked, the BFF answers 503.
            secrets.addAll(numberForms("11912345678", "11999990000"));
            secrets.add("Segredo-Nove");
            refuseOnBroker("""
                    {"source":"11912345678","destination":"11999990000","originalText":"Segredo-Nove"}""");

            assertThat(log.fromService())
                    .extracting(ExtLogRecord::getFormattedMessage)
                    .contains(
                            "Publish confirmed",
                            "Submission accepted: source=+55119****8888 destination=+55219****7777",
                            "Submission rejected: invalid source",
                            "Submission rejected: invalid destination",
                            "Submission rejected: invalid originalText",
                            "Submission rejected: invalid body")
                    .anyMatch(line -> line.startsWith("Publish failed: no broker confirm"));
            log.assertNothingPrivate(secrets);
        }
    }

    /** Sends a Submission while the broker refuses every publish. */
    private static void refuseOnBroker(String body) throws Exception {
        try (Broker broker = new Broker();
                AutoCloseable ignored = broker.refusePublishes()) {
            post(body).statusCode(503);
        }
    }
}
