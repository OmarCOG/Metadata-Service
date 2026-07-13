package com.mes.skills;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Format-preserving data tokenization for sensitive sample values.
 *
 * <p>Any field the Metadata Extraction Engine flags as {@code pci_data} or
 * {@code npi_data} must never expose its real sample values to the UI or to any
 * download. This skill replaces such a value with a non-sensitive token that
 * keeps the recognizable <em>shape</em> of the data (separators, length, a small
 * trailing hint where safe) while hiding the actual content.</p>
 *
 * <p>Masking rules by detected format:</p>
 * <ul>
 *   <li><b>Credit card</b> {@code 4111-1111-1111-1234 → ****-****-****-1234}
 *       (all digits masked except the last four; separators kept).</li>
 *   <li><b>SSN</b> {@code 123-45-6789 → ***-**-6789} (same last-four rule).</li>
 *   <li><b>Email</b> {@code jane@example.com → j***@*****.com} (first char of the
 *       local part kept, domain label fully masked, TLD kept).</li>
 *   <li><b>Name</b> {@code Jane Doe → J*** D**} (first letter of each word kept).</li>
 *   <li><b>Alphanumeric ID / anything else</b> {@code ACC-00124 → ACC-*****}
 *       (leading letter prefix kept, every other letter/digit masked, separators
 *       kept). This is the safe catch-all — it never reveals a trailing hint.</li>
 * </ul>
 *
 * <p>The masking rule is chosen from the <em>value</em> itself; {@code fieldType}
 * (the inferred data type, e.g. {@code "string"}) is an optional disambiguation
 * hint. For a PCI/NPI field the returned token is never equal to a real
 * multi-character value.</p>
 */
@Component
public class TokenizationSkill {

    private static final char MASK = '*';

    /** Domain label mask used for emails, regardless of the real label length. */
    private static final String EMAIL_DOMAIN_MASK = "*****";

    private static final Pattern SSN = Pattern.compile("\\d{3}-\\d{2}-\\d{4}");

    /**
     * Tokenizes a single value using format-preserving masking. Detects the value
     * format (credit card, SSN, email, name, alphanumeric ID) and masks
     * accordingly. Intended for values belonging to a PCI/NPI field — the result
     * never reveals the full original for a realistic sensitive value.
     *
     * @param value     the raw value to mask (returned as-is if null/blank)
     * @param fieldType inferred data type hint (may be null; currently advisory)
     * @return the tokenized, format-preserving string
     */
    public String tokenize(String value, String fieldType) {
        if (value == null) {
            return null;
        }
        if (value.isBlank()) {
            return value; // nothing sensitive in an empty cell
        }

        if (isEmail(value)) {
            return maskEmail(value);
        }
        if (isCreditCard(value) || isSsn(value)) {
            return maskKeepLastFourDigits(value);
        }
        if (isName(value)) {
            return maskName(value);
        }
        return maskAlphanumericId(value);
    }

    /**
     * Tokenizes every sample value for a field, but only when the field is
     * sensitive. Non-sensitive fields pass through unchanged (no masking) — this
     * is the enforcement point the engine calls per field.
     *
     * @param values    the field's sample values
     * @param fieldType inferred data type hint (may be null)
     * @param sensitive true when the field is flagged {@code pci_data || npi_data}
     * @return a new list: tokenized when sensitive, otherwise the values unchanged
     */
    public List<String> tokenizeSamples(List<String> values, String fieldType, boolean sensitive) {
        if (values == null) {
            return new ArrayList<>();
        }
        if (!sensitive) {
            return new ArrayList<>(values); // passthrough — no masking applied
        }
        List<String> out = new ArrayList<>(values.size());
        for (String v : values) {
            out.add(tokenize(v, fieldType));
        }
        return out;
    }

    // ── Format detection ───────────────────────────────────────────────────────

    private boolean isEmail(String v) {
        return v.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    }

    /** 13–19 digits once separators (spaces / hyphens) are stripped. */
    private boolean isCreditCard(String v) {
        if (!v.matches("[\\d \\-]+")) {
            return false;
        }
        String digits = v.replaceAll("[ \\-]", "");
        return digits.length() >= 13 && digits.length() <= 19;
    }

    private boolean isSsn(String v) {
        return SSN.matcher(v).matches();
    }

    /** One or more all-letter words separated by space, hyphen or apostrophe. */
    private boolean isName(String v) {
        return v.matches("[A-Za-z]+([ '\\-][A-Za-z]+)*");
    }

    // ── Masking primitives ───────────────────────────────────────────────────────

    /** Masks every digit except the last four; non-digits kept verbatim. */
    private String maskKeepLastFourDigits(String v) {
        int totalDigits = 0;
        for (int i = 0; i < v.length(); i++) {
            if (Character.isDigit(v.charAt(i))) {
                totalDigits++;
            }
        }
        int revealFrom = totalDigits - 4; // index (among digits) at which to start revealing
        StringBuilder out = new StringBuilder(v.length());
        int digitsSeen = 0;
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (Character.isDigit(c)) {
                out.append(digitsSeen >= revealFrom ? c : MASK);
                digitsSeen++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** {@code jane@example.com → j***@*****.com}. */
    private String maskEmail(String v) {
        int at = v.indexOf('@');
        String local = v.substring(0, at);
        String domain = v.substring(at + 1);

        String maskedLocal = keepFirstMaskRest(local);

        int lastDot = domain.lastIndexOf('.');
        String maskedDomain = lastDot > 0
                ? EMAIL_DOMAIN_MASK + domain.substring(lastDot) // "*****" + ".com"
                : EMAIL_DOMAIN_MASK;

        return maskedLocal + "@" + maskedDomain;
    }

    /** {@code Jane Doe → J*** D**}: first letter of each letter-run kept. */
    private String maskName(String v) {
        StringBuilder out = new StringBuilder(v.length());
        boolean atWordStart = true;
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (Character.isLetter(c)) {
                out.append(atWordStart ? c : MASK);
                atWordStart = false;
            } else {
                out.append(c); // separator (space / hyphen / apostrophe)
                atWordStart = true;
            }
        }
        return out.toString();
    }

    /**
     * {@code ACC-00124 → ACC-*****}: keep the leading letter prefix, then mask
     * every subsequent letter or digit; separators/punctuation kept verbatim.
     */
    private String maskAlphanumericId(String v) {
        StringBuilder out = new StringBuilder(v.length());
        boolean inLeadingPrefix = true;
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (inLeadingPrefix && Character.isLetter(c)) {
                out.append(c); // keep the leading alpha prefix (e.g. "ACC")
            } else if (Character.isLetterOrDigit(c)) {
                out.append(MASK);
                inLeadingPrefix = false;
            } else {
                out.append(c); // separator / punctuation kept
                inLeadingPrefix = false;
            }
        }
        return out.toString();
    }

    /** First character kept, every remaining character replaced with {@link #MASK}. */
    private String keepFirstMaskRest(String s) {
        if (s.isEmpty()) {
            return s;
        }
        StringBuilder out = new StringBuilder(s.length());
        out.append(s.charAt(0));
        for (int i = 1; i < s.length(); i++) {
            out.append(MASK);
        }
        return out.toString();
    }
}
