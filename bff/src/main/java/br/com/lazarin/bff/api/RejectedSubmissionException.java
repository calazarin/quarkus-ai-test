package br.com.lazarin.bff.api;

import br.com.lazarin.bff.domain.FieldError;
import java.util.List;

/** The input of a Submission is invalid; {@link ErrorResponseMapper} answers it with {@code 400}. */
final class RejectedSubmissionException extends FailedSubmissionException {

    private final transient List<FieldError> errors;

    RejectedSubmissionException(List<FieldError> errors) {
        this.errors = errors;
    }

    List<FieldError> errors() {
        return errors;
    }
}
