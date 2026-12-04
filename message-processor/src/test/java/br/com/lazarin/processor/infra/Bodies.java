package br.com.lazarin.processor.infra;

/** A broker message body as the BFF publishes it (spec S5). */
final class Bodies {

    static final String MESSAGE_ID = "8f1c2b9e-4d3a-4c55-9a1e-0b6f7d2c8a41";

    static final String VALID = """
            {"messageId":"8f1c2b9e-4d3a-4c55-9a1e-0b6f7d2c8a41","source":"+5511999998888",
             "destination":"+5521988887777","originalText":"Olá","translatedText":"Hello",
             "submittedAt":"2026-12-01T12:00:00.120Z"}""";

    private Bodies() {
    }
}
