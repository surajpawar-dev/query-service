package com.suraj.groundly.query.savedanswer;

import com.suraj.groundly.query.dto.QueryMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * What makes two questions the same question. Case, extra spaces and the punctuation at the end do
 * not count; the mode, the documents searched, how many passages are used and whether sources are
 * sent do. Only hashes are used as keys.
 *
 * @param cacheKey the question with everything that changes its answer
 * @param questionHash the question alone
 */
record SavedAnswerKey(String cacheKey, String questionHash) {

    private static final String VERSION = "v1";
    private static final String SEPARATOR = "|";
    private static final String HASH = "SHA-256";
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern END_PUNCTUATION = Pattern.compile("[\\s?.!]+$");

    static SavedAnswerKey of(
            String question,
            QueryMode mode,
            int topK,
            boolean includeSources,
            List<UUID> documentIds) {
        String normalized = normalize(question);
        String documents =
                documentIds == null
                        ? ""
                        : String.join(
                                ",",
                                documentIds.stream()
                                        .map(UUID::toString)
                                        .sorted()
                                        .distinct()
                                        .toList());
        String scope =
                String.join(
                        SEPARATOR,
                        VERSION,
                        normalized,
                        String.valueOf(mode == null ? QueryMode.ALL_DOCUMENTS : mode),
                        String.valueOf(topK),
                        String.valueOf(includeSources),
                        documents);
        return new SavedAnswerKey(sha256(scope), questionHash(question));
    }

    /** The hash of the question alone, as used to drop every saved copy of an answer. */
    static String questionHash(String question) {
        return sha256(normalize(question));
    }

    static String normalize(String question) {
        String text = Normalizer.normalize(question == null ? "" : question, Normalizer.Form.NFKC);
        text = SPACES.matcher(text.strip().toLowerCase(Locale.ROOT)).replaceAll(" ");
        return END_PUNCTUATION.matcher(text).replaceAll("");
    }

    private static String sha256(String text) {
        try {
            byte[] digest =
                    MessageDigest.getInstance(HASH).digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(HASH + " is not available", e);
        }
    }
}
