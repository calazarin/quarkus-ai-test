package br.com.lazarin.bff.api;

/** A Submission ends without the system accepting the Message; {@link ErrorResponseMapper} answers it. */
abstract sealed class FailedSubmissionException extends RuntimeException
        permits RejectedSubmissionException, UnavailableBrokerException {

    FailedSubmissionException() {
    }

    FailedSubmissionException(Throwable cause) {
        super(cause);
    }
}
