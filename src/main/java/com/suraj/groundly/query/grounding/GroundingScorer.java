package com.suraj.groundly.query.grounding;

import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.GroundingLevel;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.service.QuestionLanguage;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Scores how well the passages back an answer. Each sentence of the answer is split into its
 * content words, and the share of those words found in the passages is its support. The score is
 * the average support; sentences too short to judge are skipped. It runs on text alone, so it costs
 * no extra model call and gives the same result every time for the same answer.
 */
@Component
public class GroundingScorer {

    static final double SUPPORTED = 0.6;
    private static final double FULL_SUPPORT = 0.75;
    private static final double UNION_WEIGHT = 0.9;
    private static final int STRONG_SCORE = 70;
    private static final int PARTIAL_SCORE = 45;
    private static final int MIN_WORDS = 3;
    private static final int MAX_UNSUPPORTED = 3;
    private static final int MAX_SENTENCE_LENGTH = 240;
    private static final String ELLIPSIS = "…";

    /**
     * Whether the found passages are about the question at all: at least one of its content words
     * appears in them. A search always returns its closest passages, even when none is close, so
     * this keeps an unrelated passage from being used to make up an answer. A question in another
     * script than the passages, or with no content words, is given the benefit of the doubt.
     */
    public boolean matches(String question, List<SourceChunk> found) {
        if (found == null || found.isEmpty()) {
            return false;
        }
        String passages = joined(found);
        Set<String> asked = TextMatch.words(question);
        if (asked.isEmpty()
                || !QuestionLanguage.nonLatinScript(question)
                        .equals(QuestionLanguage.nonLatinScript(passages))) {
            return true;
        }
        Set<String> inPassages = TextMatch.words(passages);
        return asked.stream().anyMatch(inPassages::contains);
    }

    /** Scores {@code answer} against {@code sources}; null when there is nothing to compare. */
    public Grounding score(String answer, List<SourceChunk> sources) {
        if (answer == null || answer.isBlank() || sources == null || sources.isEmpty()) {
            return null;
        }
        String passages = joined(sources);
        if (!QuestionLanguage.nonLatinScript(answer)
                .equals(QuestionLanguage.nonLatinScript(passages))) {
            return Grounding.notChecked();
        }
        List<Set<String>> sourceWords =
                sources.stream().map(source -> TextMatch.words(source.content())).toList();
        Set<String> allWords = TextMatch.words(passages);

        int checked = 0;
        int supported = 0;
        double total = 0;
        List<String> unsupported = new ArrayList<>();
        for (String sentence : TextMatch.sentences(answer)) {
            Set<String> words = TextMatch.words(sentence);
            if (words.size() < MIN_WORDS) {
                continue;
            }
            double support = support(words, sourceWords, allWords);
            checked++;
            total += Math.min(1, support / FULL_SUPPORT);
            if (support >= SUPPORTED) {
                supported++;
            } else if (unsupported.size() < MAX_UNSUPPORTED) {
                unsupported.add(shortened(sentence));
            }
        }
        if (checked == 0) {
            return Grounding.notChecked();
        }
        int score = (int) Math.round(100 * total / checked);
        return new Grounding(score, levelOf(score), supported, checked, List.copyOf(unsupported));
    }

    private static String joined(List<SourceChunk> sources) {
        return String.join(
                " ", sources.stream().map(SourceChunk::content).filter(Objects::nonNull).toList());
    }

    private static double support(
            Set<String> words, List<Set<String>> sourceWords, Set<String> allWords) {
        double best = 0;
        for (Set<String> source : sourceWords) {
            best = Math.max(best, TextMatch.share(words, source));
        }
        return Math.max(best, UNION_WEIGHT * TextMatch.share(words, allWords));
    }

    private static GroundingLevel levelOf(int score) {
        if (score >= STRONG_SCORE) {
            return GroundingLevel.STRONG;
        }
        return score >= PARTIAL_SCORE ? GroundingLevel.PARTIAL : GroundingLevel.WEAK;
    }

    private static String shortened(String sentence) {
        return sentence.length() <= MAX_SENTENCE_LENGTH
                ? sentence
                : sentence.substring(0, MAX_SENTENCE_LENGTH).strip() + ELLIPSIS;
    }
}
