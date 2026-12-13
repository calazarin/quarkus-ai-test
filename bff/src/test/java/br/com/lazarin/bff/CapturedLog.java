package br.com.lazarin.bff;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.regex.Pattern;
import org.jboss.logmanager.ExtLogRecord;
import org.jboss.logmanager.LogContext;
import org.jboss.logmanager.formatters.PatternFormatter;

/** Collects every record that reaches the root logger until closed. */
public final class CapturedLog extends Handler implements AutoCloseable {

    private static final Pattern RAW_E164 = Pattern.compile("\\+55\\d{11}");

    private final List<ExtLogRecord> records = new CopyOnWriteArrayList<>();

    private CapturedLog() {
    }

    public static CapturedLog start() {
        CapturedLog log = new CapturedLog();
        LogContext.getLogContext().getLogger("").addHandler(log);
        return log;
    }

    /** The records logged by the classes of this service, in order. */
    public List<ExtLogRecord> fromService() {
        return records.stream()
                .filter(r -> r.getLoggerName().startsWith("br.com.lazarin.bff."))
                .toList();
    }

    /**
     * Fails if any captured line, in its MDC, message or exception chain, shows
     * a raw E.164 number or any of the given values.
     */
    public void assertNothingPrivate(List<String> privateValues) {
        PatternFormatter formatter = new PatternFormatter("%X %s%e");
        assertThat(records).isNotEmpty().allSatisfy(record ->
                assertThat(formatter.format(record))
                        .doesNotContainPattern(RAW_E164)
                        .doesNotContain(privateValues));
    }

    @Override
    public void publish(LogRecord record) {
        ExtLogRecord extended = ExtLogRecord.wrap(record);
        // The MDC is read lazily from the logging thread: snapshot it before it is cleared.
        extended.copyMdc();
        records.add(extended);
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() {
        LogContext.getLogContext().getLogger("").removeHandler(this);
    }
}
