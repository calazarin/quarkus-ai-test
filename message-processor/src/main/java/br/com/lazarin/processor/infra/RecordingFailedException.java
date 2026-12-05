package br.com.lazarin.processor.infra;

import com.mongodb.MongoException;

/**
 * A Message could not be recorded or its status could not be stored. The reason
 * names the kind of failure and, if MongoDB gave one, its error code. The
 * original exception is deliberately not kept as the cause: a report of a
 * refused write can quote the Message.
 */
class RecordingFailedException extends RuntimeException {

    RecordingFailedException(RuntimeException failure) {
        super(failure.getClass().getSimpleName()
                + (failure instanceof MongoException mongo ? ", code " + mongo.getCode() : ""));
    }

    RecordingFailedException(String reason) {
        super(reason);
    }
}
