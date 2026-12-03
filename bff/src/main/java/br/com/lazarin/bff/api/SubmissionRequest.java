package br.com.lazarin.bff.api;

/**
 * The raw input of a Submission, as typed: nothing is validated or
 * normalized yet. Unknown JSON fields are ignored.
 */
public record SubmissionRequest(
        String source,
        String destination,
        String originalText,
        String translatedText) {

    /** Redacted: the default record form would print raw phones and texts. */
    @Override
    public String toString() {
        return "SubmissionRequest[redacted]";
    }
}
