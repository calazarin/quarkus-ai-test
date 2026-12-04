package br.com.lazarin.bff.infra;

/** The broker did not confirm a publish; see {@link MessagePublisher#publish}. */
public class UnconfirmedPublishException extends RuntimeException {

    UnconfirmedPublishException(Throwable cause) {
        super("publish not confirmed by the broker", cause);
    }
}
