package br.com.lazarin.bff.api;

import br.com.lazarin.bff.domain.FieldError;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.ext.Provider;
import jakarta.ws.rs.ext.ReaderInterceptor;
import jakarta.ws.rs.ext.ReaderInterceptorContext;
import java.io.CharConversionException;
import java.io.IOException;
import java.util.List;
import org.jboss.logging.Logger;

/**
 * Rejects a request body that cannot be read (malformed JSON, no object, a
 * field holding an object or array, or no body at all) as the single invalid
 * field {@code body} (spec S4). Resources therefore never receive a
 * {@code null} body.
 *
 * <p>It acts only while the request body is read, so the same Jackson failures
 * raised anywhere else stay server errors.
 */
@Provider
public class UnreadableBodyInterceptor implements ReaderInterceptor {

    private static final Logger LOG = Logger.getLogger(UnreadableBodyInterceptor.class);

    @Override
    public Object aroundReadFrom(ReaderInterceptorContext context) throws IOException {
        Object body;
        try {
            body = context.proceed();
        } catch (MismatchedInputException | CharConversionException wrongShapeOrEncoding) {
            throw unreadableBody();
        } catch (WebApplicationException failure) {
            // Quarkus REST wraps JSON syntax errors this way.
            if (failure.getCause() instanceof JsonProcessingException) {
                throw unreadableBody();
            }
            // Logged by status only: this failure and its cause can quote the body, which holds Message texts.
            LOG.warnf("Submission body not read: HTTP %d", failure.getResponse().getStatus());
            throw failure;
        }
        if (body == null) {
            throw unreadableBody();
        }
        return body;
    }

    private static RejectedSubmissionException unreadableBody() {
        return new RejectedSubmissionException(
                List.of(new FieldError("body", "must be a JSON object with text fields")));
    }
}
