package br.com.lazarin.bff.api;

import static br.com.lazarin.bff.Submissions.PRIVATE_VALUES;
import static br.com.lazarin.bff.Submissions.VALID;
import static br.com.lazarin.bff.Submissions.accepted;
import static br.com.lazarin.bff.Submissions.post;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.lazarin.bff.CapturedLog;
import io.quarkus.test.junit.QuarkusTest;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Spec S11: what a Submission leaves in the log. */
@QuarkusTest
class SubmissionLogTest {

    private CapturedLog log;

    // Not a field initializer: Quarkus constructs a second, discarded instance whose capture nobody would close.
    @BeforeEach
    void startCapturing() {
        log = CapturedLog.start();
    }

    @AfterEach
    void stopCapturing() {
        log.close();
    }

    @Test
    void logsConfirmedPublishAndAcceptedSubmissionWithMessageId() {
        String messageId = accepted(VALID);

        assertThat(log.fromService())
                .extracting(ExtLogRecord::getFormattedMessage)
                .containsExactly(
                        "Publish confirmed",
                        "Submission accepted: source=+55119****8888 destination=+55219****7777");
        assertThat(log.fromService())
                .allSatisfy(line -> assertThat(line.getMdc("messageId")).isEqualTo(messageId));
    }

    @Test
    void logsRejectedSubmissionNamingOnlyTheInvalidFields() {
        // An accepted Submission first: its Message ID must not stick to what follows.
        accepted(VALID);
        post(VALID.replace("Olá", " ").replace("(11) 99999-8888", "(10) 99999-8888")).statusCode(400);

        ExtLogRecord line = log.fromService().getLast();
        assertThat(line.getFormattedMessage()).isEqualTo("Submission rejected: invalid source, originalText");
        assertThat(line.getMdc("messageId")).isNull();
    }

    @Test
    void logsUnreadableBodyAsRejectedSubmission() {
        post(VALID + "garbage").statusCode(400);

        assertThat(log.fromService())
                .extracting(ExtLogRecord::getFormattedMessage)
                .containsExactly("Submission rejected: invalid body");
    }

    @Test
    void neverLogsAPhoneOrText() {
        accepted(VALID);
        post(VALID.replace("21988887777", "20988887777")).statusCode(400);
        post(VALID.replace("\"(11) 99999-8888\"", "[\"(11) 99999-8888\"]")).statusCode(400);
        post(VALID + "garbage").statusCode(400);

        log.assertNothingPrivate(PRIVATE_VALUES);
    }
}
