package com.suraj.groundly.query.watch;

import com.suraj.groundly.query.dto.SourceChunk;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/** How a check tells whether a watched answer would change. */
final class AnswerFingerprint {

    private static final String HASH = "SHA-256";
    private static final String NOTHING = "none";
    private static final char SEPARATOR = '\n';
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern CITATIONS = Pattern.compile("\\[\\d+(?:\\s*,\\s*\\d+)*]");
    private static final Pattern END_MARKS = Pattern.compile("[\\s.!?]+$");

    private AnswerFingerprint() {}

    /**
     * A fingerprint of the passages, by their text alone and in any order. Re-reading a file or
     * uploading the same text as a new version keeps it; new, changed or missing text changes it.
     */
    static String ofSources(List<SourceChunk> sources) {
        if (sources == null || sources.isEmpty()) {
            return sha256(NOTHING);
        }
        String joined =
                String.join(
                        String.valueOf(SEPARATOR),
                        sources.stream()
                                .map(SourceChunk::content)
                                .filter(Objects::nonNull)
                                .map(AnswerFingerprint::flat)
                                .sorted()
                                .distinct()
                                .toList());
        return sha256(joined);
    }

    /** True when two answers say the same words, ignoring case, spacing and citation numbers. */
    static boolean sameAnswer(String one, String other) {
        return flat(CITATIONS.matcher(nullToEmpty(one)).replaceAll(" "))
                .equals(flat(CITATIONS.matcher(nullToEmpty(other)).replaceAll(" ")));
    }

    private static String flat(String text) {
        String flat = SPACES.matcher(text.toLowerCase(Locale.ROOT)).replaceAll(" ").strip();
        return END_MARKS.matcher(flat).replaceAll("");
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance(HASH)
                                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(HASH + " is not available", e);
        }
    }
}
