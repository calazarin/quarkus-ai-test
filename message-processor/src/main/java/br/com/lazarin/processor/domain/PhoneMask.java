package br.com.lazarin.processor.domain;

import java.util.regex.Pattern;

/**
 * The only form in which a phone number may leave this service in a log line
 * (spec S2, S11). The Processor does not validate phones, so a value may arrive
 * in any shape: anything not in the normalized form is masked in full.
 */
public final class PhoneMask {

    private static final Pattern NORMALIZED = Pattern.compile("\\+55\\d{11}");
    private static final int NORMALIZED_LENGTH = 14;
    private static final int KEEP_START = 6;
    private static final int KEEP_END = 4;

    private PhoneMask() {
    }

    /**
     * Masks a number in the normalized form of spec S2, keeping {@code +55},
     * the DDD, the first digit and the last 4: {@code +5511999998888} becomes
     * {@code +55119****8888}.
     *
     * <p>Accepts any string. Anything not shaped like a normalized number is
     * fully masked, because this service cannot tell which part of it is safe
     * to show. {@code null} gives an empty string.
     */
    public static String mask(String phone) {
        if (phone == null) {
            return "";
        }
        if (!NORMALIZED.matcher(phone).matches()) {
            return "*".repeat(phone.length());
        }
        return phone.substring(0, KEEP_START)
                + "*".repeat(NORMALIZED_LENGTH - KEEP_START - KEEP_END)
                + phone.substring(NORMALIZED_LENGTH - KEEP_END);
    }
}
