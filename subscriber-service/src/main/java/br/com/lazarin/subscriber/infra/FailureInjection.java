package br.com.lazarin.subscriber.infra;

import jakarta.annotation.Priority;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InvocationContext;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.util.concurrent.ThreadLocalRandom;
import org.jboss.logging.Logger;

/**
 * The filter that injects failures into {@link FailureInjectable} calls, so
 * that retries and dead-lettering can be demonstrated (spec S10). Every
 * affected call logs one WARN line.
 */
@FailureInjectable
@Interceptor
@Priority(Interceptor.Priority.APPLICATION)
public class FailureInjection {

    private static final Logger LOG = Logger.getLogger(FailureInjection.class);

    private final FailureSettings settings;

    FailureInjection(FailureSettings settings) {
        this.settings = settings;
    }

    @AroundInvoke
    Object inject(InvocationContext call) throws Exception {
        // nextDouble() is in [0, 1), so rate 0.0 never affects a call and 1.0 always does.
        if (ThreadLocalRandom.current().nextDouble() < settings.failRate()) {
            switch (settings.failMode()) {
                case CLIENT_ERROR -> fail(Response.Status.BAD_REQUEST);
                case SERVER_ERROR -> fail(Response.Status.SERVICE_UNAVAILABLE);
                case TIMEOUT -> delay();
                case NONE -> {
                }
            }
        }
        return call.proceed();
    }

    private static void fail(Response.Status status) {
        LOG.warnf("Injected failure: answering %d", status.getStatusCode());
        throw new WebApplicationException(status);
    }

    // Holds the request's worker thread on purpose: to the caller this is a slow Subscriber.
    private void delay() throws InterruptedException {
        LOG.warnf("Injected failure: delaying the answer by %s", settings.failDelay());
        Thread.sleep(settings.failDelay());
    }
}
