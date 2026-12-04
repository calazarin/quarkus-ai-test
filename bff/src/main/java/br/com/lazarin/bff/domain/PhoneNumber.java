package br.com.lazarin.bff.domain;

import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * A Brazilian mobile number in its normalized E.164 form,
 * {@code +55} + DDD + {@code 9} + 8 digits (spec S2).
 *
 * <p>Instances exist only for valid numbers: obtain one with {@link #parse}.
 * All knowledge of accepted input formats, the ANATEL area code list and
 * masking lives here.
 *
 * @param e164 the normalized number, e.g. {@code +5511999998888}
 */
public record PhoneNumber(String e164) {

    /** @throws IllegalArgumentException if {@code e164} is not a normalized mobile number; use {@link #parse} for input */
    public PhoneNumber {
        if (e164 == null || !E164.matcher(e164).matches()) {
            throw new IllegalArgumentException("not a normalized Brazilian mobile number");
        }
    }

    private static final Pattern SEPARATORS = Pattern.compile("[\\s()\\-.]");
    private static final Pattern E164 = Pattern.compile("\\+55[1-9][1-9]9\\d{8}");
    private static final Pattern NATIONAL_MOBILE = Pattern.compile("[1-9][1-9]9\\d{8}");
    private static final int NATIONAL_WITH_COUNTRY_CODE_LENGTH = 13;
    private static final int NORMALIZED_LENGTH = 14;
    private static final int MASK_KEEP_START = 6;
    private static final int MASK_KEEP_END = 4;

    /** The 67 area codes (DDD) assigned by ANATEL. */
    private static final Set<String> AREA_CODES = Stream.of(
            IntStream.rangeClosed(11, 19),
            IntStream.of(21, 22, 24, 27, 28),
            IntStream.rangeClosed(31, 35),
            IntStream.of(37, 38),
            IntStream.rangeClosed(41, 49),
            IntStream.of(51, 53, 54, 55),
            IntStream.rangeClosed(61, 69),
            IntStream.of(71, 73, 74, 75, 77, 79),
            IntStream.rangeClosed(81, 89),
            IntStream.rangeClosed(91, 99))
            .flatMapToInt(s -> s)
            .mapToObj(Integer::toString)
            .collect(Collectors.toUnmodifiableSet());

    /**
     * Normalizes loosely formatted input.
     *
     * <p>Spaces, parentheses, hyphens and dots are ignored, and a leading
     * {@code +55} or {@code 55} country code is optional.
     *
     * @param raw what the person typed; may be {@code null}
     * @return the number, or empty when the input is not a Brazilian mobile
     *         number with a valid DDD (landlines and foreign numbers included)
     */
    public static Optional<PhoneNumber> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String digits = SEPARATORS.matcher(raw).replaceAll("");
        if (digits.startsWith("+55")) {
            digits = digits.substring(3);
        } else if (digits.length() == NATIONAL_WITH_COUNTRY_CODE_LENGTH && digits.startsWith("55")) {
            // Only a 13-digit string can carry the country code: "55" is also the DDD of Rio Grande do Sul.
            digits = digits.substring(2);
        }
        if (!NATIONAL_MOBILE.matcher(digits).matches()
                || !AREA_CODES.contains(digits.substring(0, 2))) {
            return Optional.empty();
        }
        return Optional.of(new PhoneNumber("+55" + digits));
    }

    /**
     * The only form in which a number may appear in logs (specs S2, S11):
     * {@code +5511999998888} becomes {@code +55119****8888}, keeping
     * {@code +55}, the DDD, the first digit and the last 4.
     *
     * <p>Accepts any string. Anything that is not 14 characters starting with
     * {@code +55} is fully masked, because nothing tells which part of it is
     * safe to show. {@code null} gives an empty string.
     */
    public static String mask(String value) {
        if (value == null) {
            return "";
        }
        if (value.length() != NORMALIZED_LENGTH || !value.startsWith("+55")) {
            return "*".repeat(value.length());
        }
        return value.substring(0, MASK_KEEP_START)
                + "*".repeat(NORMALIZED_LENGTH - MASK_KEEP_START - MASK_KEEP_END)
                + value.substring(NORMALIZED_LENGTH - MASK_KEEP_END);
    }

    /** Masked, so that printing a number by accident leaks nothing. */
    @Override
    public String toString() {
        return mask(e164);
    }
}
