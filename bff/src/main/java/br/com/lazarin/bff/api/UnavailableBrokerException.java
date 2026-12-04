package br.com.lazarin.bff.api;

/** A valid Submission could not be published; {@link ErrorResponseMapper} answers it with {@code 503}. */
final class UnavailableBrokerException extends FailedSubmissionException {

    UnavailableBrokerException(Throwable cause) {
        super(cause);
    }
}
