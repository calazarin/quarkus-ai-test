package br.com.lazarin.bff.api;

import br.com.lazarin.bff.domain.FieldError;
import java.util.List;

/** A Submission cannot be accepted; {@link ErrorResponseMapper} answers it with {@code 400}. */
class RejectedSubmissionException extends RuntimeException {

    private final transient List<FieldError> errors;

    RejectedSubmissionException(List<FieldError> errors) {
        this.errors = errors;
    }

    List<FieldError> errors() {
        return errors;
    }
}
