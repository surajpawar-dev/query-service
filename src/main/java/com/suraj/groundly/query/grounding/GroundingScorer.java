package com.suraj.groundly.query.grounding;

import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.GroundingLevel;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.service.QuestionLanguage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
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
    private static final int MIN_WORD_LENGTH = 3;
    private static final int MAX_UNSUPPORTED = 3;
    private static final int MAX_SENTENCE_LENGTH = 240;
    private static final String ELLIPSIS = "…";

    private static final Pattern CODE_BLOCK = Pattern.compile("(?s)```.*?```");
    private static final Pattern CITATION = Pattern.compile("\\s*\\[\\d+(?:\\s*,\\s*\\d+)*]");
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?।])\\s+|\\n+");
    private static final Pattern MARKUP = Pattern.compile("^[\\s>*#\\-+\\d.)]+|[*_`]");
    private static final Pattern NOT_WORD = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");
    private static final Set<String> STOP_WORDS =
            Set.of(
                    "the", "and", "are", "for", "was", "were", "this", "that", "with", "from",
                    "your", "you", "they", "them", "their", "its", "has", "have", "had", "can",
                    "will", "would", "should", "could", "may", "not", "but", "all", "any", "each",
                    "also", "into", "than", "then", "there", "here", "which", "what", "when", "who",
                    "why", "where", "how", "per", "our", "out", "about", "been", "being", "does",
                    "did", "only", "more", "most", "such", "some", "these", "those", "one", "two");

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
        Set<String> asked = words(question);
        if (asked.isEmpty()
                || !QuestionLanguage.nonLatinScript(question)
                        .equals(QuestionLanguage.nonLatinScript(passages))) {
            return true;
        }
        Set<String> inPassages = words(passages);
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
                sources.stream().map(source -> words(source.content())).toList();
        Set<String> allWords = words(passages);

        int checked = 0;
        int supported = 0;
        double total = 0;
        List<String> unsupported = new ArrayList<>();
        for (String sentence : sentences(answer)) {
            Set<String> words = words(sentence);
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
            best = Math.max(best, share(words, source));
        }
        return Math.max(best, UNION_WEIGHT * share(words, allWords));
    }

    private static double share(Set<String> words, Set<String> in) {
        long found = words.stream().filter(in::contains).count();
        return (double) found / words.size();
    }

    private static GroundingLevel levelOf(int score) {
        if (score >= STRONG_SCORE) {
            return GroundingLevel.STRONG;
        }
        return score >= PARTIAL_SCORE ? GroundingLevel.PARTIAL : GroundingLevel.WEAK;
    }

    static List<String> sentences(String answer) {
        String text = CITATION.matcher(CODE_BLOCK.matcher(answer).replaceAll(" ")).replaceAll("");
        List<String> sentences = new ArrayList<>();
        for (String part : SENTENCE_END.split(text)) {
            String sentence = MARKUP.matcher(part).replaceAll("").strip();
            if (!sentence.isEmpty()) {
                sentences.add(sentence);
            }
        }
        return sentences;
    }

    static Set<String> words(String text) {
        Set<String> words = new HashSet<>();
        if (text == null) {
            return words;
        }
        for (String raw : NOT_WORD.split(text.toLowerCase(Locale.ROOT))) {
            String word = stem(raw);
            if (word.codePointCount(0, word.length()) >= MIN_WORD_LENGTH
                    && !STOP_WORDS.contains(word)) {
                words.add(word);
            }
        }
        return words;
    }

    /** Drops a plural or possessive s, so "claims" matches "claim". */
    private static String stem(String word) {
        if (word.length() > MIN_WORD_LENGTH + 1 && word.endsWith("s") && !word.endsWith("ss")) {
            return word.substring(0, word.length() - 1);
        }
        return word;
    }

    private static String shortened(String sentence) {
        return sentence.length() <= MAX_SENTENCE_LENGTH
                ? sentence
                : sentence.substring(0, MAX_SENTENCE_LENGTH).strip() + ELLIPSIS;
    }
}
