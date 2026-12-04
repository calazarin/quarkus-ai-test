package br.com.lazarin.subscriber.api;

import br.com.lazarin.subscriber.domain.InvalidMessageException;
import br.com.lazarin.subscriber.domain.Message;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;
import jakarta.ws.rs.ext.ReaderInterceptor;
import jakarta.ws.rs.ext.ReaderInterceptorContext;
import java.io.IOException;
import org.jboss.logging.Logger;
import org.jboss.logging.MDC;

/**
 * Marks the receipt of a Delivery: from the moment the request body is read as
 * a {@link Message} until the response is sent, every log line of the request
 * carries its {@code messageId} in the MDC (spec S11). Code that handles a
 * request does not manage the MDC itself.
 *
 * <p>A request without a usable Message is never marked; one with an empty or
 * {@code null} body is rejected with {@link InvalidMessageException}.
 */
@Provider
public class DeliveryReceipt implements ReaderInterceptor, ContainerResponseFilter {

    private static final Logger LOG = Logger.getLogger(DeliveryReceipt.class);
    private static final String MDC_KEY = "messageId";

    @Override
    public Object aroundReadFrom(ReaderInterceptorContext context) throws IOException, WebApplicationException {
        Object body = context.proceed();
        if (context.getType() != Message.class) {
            return body;
        }
        // Rejected here, not in the resource, so that nothing between the two ever sees a missing Message.
        if (body == null) {
            throw new InvalidMessageException("body is required");
        }
        MDC.put(MDC_KEY, ((Message) body).messageId());
        LOG.info("Delivery received");
        return body;
    }

    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) {
        MDC.remove(MDC_KEY);
    }
}
