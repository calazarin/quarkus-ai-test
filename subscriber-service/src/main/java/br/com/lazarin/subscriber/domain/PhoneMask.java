package br.com.lazarin.subscriber.domain;

/**
 * The only form in which a phone number may leave this service in a log line
 * (spec S2, S11).
 */
public final class PhoneMask {

    private static final int KEEP_START = 6;
    private static final int KEEP_END = 4;

    private PhoneMask() {
    }

    /**
     * Keeps the first 6 and the last 4 characters and turns the rest into
     * {@code *}: {@code +5511999998888} becomes {@code +55119****8888}.
     *
     * <p>Accepts any string. One too short to have a middle is fully masked,
     * and {@code null} gives an empty string.
     */
    public static String mask(String phone) {
        if (phone == null) {
            return "";
        }
        int hidden = phone.length() - KEEP_START - KEEP_END;
        if (hidden <= 0) {
            return "*".repeat(phone.length());
        }
        return phone.substring(0, KEEP_START) + "*".repeat(hidden) + phone.substring(phone.length() - KEEP_END);
    }
}
