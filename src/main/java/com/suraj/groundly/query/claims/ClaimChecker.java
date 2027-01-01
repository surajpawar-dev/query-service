package com.suraj.groundly.query.claims;

import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.grounding.TextMatch;
import com.suraj.groundly.query.service.Citations;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Decides what the found passages say about one sentence, by comparing words and numbers. A passage
 * sentence that shares most of the claim's words is on the same point: if it also gives the same
 * numbers and the same yes or no, it supports the claim; if it gives other numbers, or says not
 * where the claim does not (or the other way round), it contradicts it.
 */
@Component
public class ClaimChecker {

    /** Share of the claim's words a passage sentence needs to be on the same point. */
    static final double SAME_POINT = 0.5;

    /** Share of the claim's words a passage sentence needs to back the claim. */
    static final double SUPPORTED = 0.6;

    /** Share of the claim's words a whole passage needs when they are spread over sentences. */
    static final double SUPPORTED_BY_PASSAGE = 0.8;

    static final int MIN_TERMS = 2;
    static final String REASON_SAME = "The document says the same.";
    static final String REASON_OPPOSITE = "The document says the opposite.";
    static final String REASON_NOT_FOUND = "Nothing in the documents says this.";
    static final String REASON_TOO_SHORT = "Too short to check.";
    private static final String REASON_NUMBERS = "The document says %s, not %s.";
    private static final String NUMBER_JOINER = " or ";

    /** The verdict on {@code claim}, the sentence at {@code index}, given the found passages. */
    public ClaimResult check(int index, String claim, List<SourceChunk> found) {
        Set<String> claimTerms = TextMatch.terms(claim);
        if (claimTerms.size() < MIN_TERMS) {
            return new ClaimResult(index, claim, ClaimVerdict.NOT_CHECKED, REASON_TOO_SHORT, null);
        }
        Best best = closest(claimTerms, found);
        if (best == null || best.share() < SAME_POINT) {
            return supportedByPassage(index, claim, claimTerms, found, best);
        }
        String conflict = conflict(claim, best.sentence());
        if (conflict != null) {
            return result(index, claim, ClaimVerdict.CONTRADICTED, conflict, best);
        }
        if (best.share() >= SUPPORTED) {
            return result(index, claim, ClaimVerdict.SUPPORTED, REASON_SAME, best);
        }
        return supportedByPassage(index, claim, claimTerms, found, best);
    }

    /**
     * A claim can join two sentences of one passage, so when no single sentence backs it, the whole
     * passage may.
     */
    private static ClaimResult supportedByPassage(
            int index, String claim, Set<String> claimTerms, List<SourceChunk> found, Best best) {
        if (best != null
                && TextMatch.share(claimTerms, TextMatch.terms(best.chunk().content()))
                        >= SUPPORTED_BY_PASSAGE
                && conflict(claim, best.chunk().content()) == null) {
            return result(index, claim, ClaimVerdict.SUPPORTED, REASON_SAME, best);
        }
        return new ClaimResult(index, claim, ClaimVerdict.NOT_FOUND, REASON_NOT_FOUND, null);
    }

    /** Why the passage sentence contradicts the claim, or {@code null} when it does not. */
    static String conflict(String claim, String passage) {
        Set<String> claimed = TextMatch.numbers(claim);
        Set<String> stated = TextMatch.numbers(passage);
        if (!claimed.isEmpty() && !stated.isEmpty()) {
            Set<String> onlyClaimed = new LinkedHashSet<>(claimed);
            onlyClaimed.removeAll(stated);
            Set<String> onlyStated = new LinkedHashSet<>(stated);
            onlyStated.removeAll(claimed);
            if (!onlyClaimed.isEmpty() && !onlyStated.isEmpty()) {
                return REASON_NUMBERS.formatted(
                        String.join(NUMBER_JOINER, onlyStated),
                        String.join(NUMBER_JOINER, onlyClaimed));
            }
        }
        if (TextMatch.negated(claim) != TextMatch.negated(passage)) {
            return REASON_OPPOSITE;
        }
        return null;
    }

    /** The passage sentence that shares the most of the claim's words; the first on a tie. */
    private static Best closest(Set<String> claimTerms, List<SourceChunk> found) {
        Best best = null;
        for (SourceChunk chunk : found == null ? List.<SourceChunk>of() : found) {
            for (String sentence : TextMatch.sentences(chunk.content())) {
                double share = TextMatch.share(claimTerms, TextMatch.terms(sentence));
                if (best == null || share > best.share()) {
                    best = new Best(chunk, sentence, share);
                }
            }
        }
        return best;
    }

    private static ClaimResult result(
            int index, String claim, ClaimVerdict verdict, String reason, Best best) {
        SourceChunk chunk = best.chunk();
        ClaimSource source =
                new ClaimSource(
                        chunk.documentId(),
                        chunk.chunkId(),
                        chunk.chunkOrder(),
                        Citations.fileNameOf(chunk),
                        Citations.pageOf(chunk),
                        best.sentence(),
                        chunk.content());
        return new ClaimResult(index, claim, verdict, reason, source);
    }

    private record Best(SourceChunk chunk, String sentence, double share) {}
}
