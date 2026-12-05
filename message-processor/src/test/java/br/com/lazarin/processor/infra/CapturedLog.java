package br.com.lazarin.processor.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jboss.logmanager.ExtHandler;
import org.jboss.logmanager.ExtLogRecord;
import org.jboss.logmanager.formatters.PatternFormatter;

/** The records a logger, and those below it, publish while this is open; {@code ""} is the root logger. */
final class CapturedLog implements AutoCloseable {

    private final List<ExtLogRecord> records = new CopyOnWriteArrayList<>();
    private final Logger logger;
    private final ExtHandler handler = new ExtHandler() {
        @Override
        protected void doPublish(ExtLogRecord record) {
            record.copyAll();
            records.add(record);
        }
    };

    CapturedLog(String loggerName) {
        logger = Logger.getLogger(loggerName);
        logger.addHandler(handler);
    }

    List<ExtLogRecord> records() {
        return records;
    }

    /** The records at ERROR or above. */
    List<ExtLogRecord> errors() {
        return records.stream()
                .filter(record -> record.getLevel().intValue() >= Level.SEVERE.intValue())
                .toList();
    }

    /** Fails if any record shows one of {@code secrets} in its MDC, message or stack trace. */
    void assertNeverShows(String... secrets) {
        PatternFormatter everything = new PatternFormatter("%X %s%e");
        assertThat(records).allSatisfy(record -> assertThat(everything.format(record)).doesNotContain(secrets));
    }

    @Override
    public void close() {
        logger.removeHandler(handler);
    }
}
