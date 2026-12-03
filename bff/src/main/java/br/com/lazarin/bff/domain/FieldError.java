package br.com.lazarin.bff.domain;

/**
 * A rule violated by one input field of a Submission.
 *
 * @param field the request field name, e.g. {@code source}
 * @param message what is wrong, readable by the person who typed it
 */
public record FieldError(String field, String message) {
}
