package com.suraj.groundly.query.grounding;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plain-text helpers for comparing a statement with document passages: splitting text into
 * sentences, its content words, the numbers it states and whether it is negated. They work on words
 * alone, so they cost nothing to run and give the same result every time.
 */
public final class TextMatch {

    private static final int MIN_WORD_LENGTH = 3;
    private static final int ADVERB_MIN_LENGTH = 5;
    private static final String ADVERB_ENDING = "ly";
    private static final Pattern CODE_BLOCK = Pattern.compile("(?s)```.*?```");
    private static final Pattern CITATION = Pattern.compile("\\s*\\[\\d+(?:\\s*,\\s*\\d+)*]");
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?।])\\s+");
    private static final Pattern LINE_BREAK = Pattern.compile("\\n+");
    private static final Pattern LIST_MARKER = Pattern.compile("^\\s*(?:[>*#+\\-•]+|\\d+[.)])\\s+");
    private static final Pattern EMPHASIS = Pattern.compile("[*_`]");
    private static final Pattern NOT_WORD = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");
    private static final Pattern DIGITS = Pattern.compile("\\d+(?:[.,]\\d+)*");
    private static final Pattern NEGATION =
            Pattern.compile(
                    "\\b(?:not|no|never|none|nor|neither|without|cannot|can['’]t|won['’]t|isn['’]t"
                            + "|aren['’]t|wasn['’]t|weren['’]t|doesn['’]t|don['’]t|didn['’]t"
                            + "|shouldn['’]t|mustn['’]t)\\b",
                    Pattern.CASE_INSENSITIVE);
    private static final Set<String> STOP_WORDS =
            Set.of(
                    "the", "and", "are", "for", "was", "were", "this", "that", "with", "from",
                    "your", "you", "they", "them", "their", "its", "has", "have", "had", "can",
                    "will", "would", "should", "could", "may", "not", "but", "all", "any", "each",
                    "also", "into", "than", "then", "there", "here", "which", "what", "when", "who",
                    "why", "where", "get", "how", "per", "our", "out", "about", "been", "being",
                    "does", "did", "only", "more", "most", "such", "some", "these", "those", "one",
                    "two", "every", "very", "just", "never", "none", "nor", "without", "cannot");
    private static final Map<String, String> NUMBER_WORDS =
            Map.ofEntries(
                    Map.entry("one", "1"),
                    Map.entry("two", "2"),
                    Map.entry("three", "3"),
                    Map.entry("four", "4"),
                    Map.entry("five", "5"),
                    Map.entry("six", "6"),
                    Map.entry("seven", "7"),
                    Map.entry("eight", "8"),
                    Map.entry("nine", "9"),
                    Map.entry("ten", "10"),
                    Map.entry("eleven", "11"),
                    Map.entry("twelve", "12"),
                    Map.entry("fifteen", "15"),
                    Map.entry("twenty", "20"),
                    Map.entry("thirty", "30"),
                    Map.entry("hundred", "100"));

    private TextMatch() {}

    /** The sentences of a text, with citation marks, code blocks and list markers taken out. */
    public static List<String> sentences(String text) {
        List<String> sentences = new ArrayList<>();
        if (text == null) {
            return sentences;
        }
        String plain = CITATION.matcher(CODE_BLOCK.matcher(text).replaceAll(" ")).replaceAll("");
        for (String line : LINE_BREAK.split(plain)) {
            String unmarked = LIST_MARKER.matcher(line).replaceFirst("");
            for (String part : SENTENCE_END.split(unmarked)) {
                String sentence = EMPHASIS.matcher(part).replaceAll("").strip();
                if (!sentence.isEmpty()) {
                    sentences.add(sentence);
                }
            }
        }
        return sentences;
    }

    /** The content words of a text: lower case, no short or common words, plurals made single. */
    public static Set<String> words(String text) {
        Set<String> words = new HashSet<>();
        if (text == null) {
            return words;
        }
        for (String raw : NOT_WORD.split(text.toLowerCase(Locale.ROOT))) {
            String word = stem(raw);
            if (word.codePointCount(0, word.length()) >= MIN_WORD_LENGTH
                    && !STOP_WORDS.contains(word)
                    && !NUMBER_WORDS.containsKey(word)) {
                words.add(word);
            }
        }
        return words;
    }

    /** The content words that are not numbers, the ones that say what a sentence is about. */
    public static Set<String> terms(String text) {
        Set<String> terms = words(text);
        terms.removeIf(word -> DIGITS.matcher(word).matches());
        return terms;
    }

    /** The numbers a text states, in digits or as a small number word: "three days" gives 3. */
    public static Set<String> numbers(String text) {
        Set<String> numbers = new LinkedHashSet<>();
        if (text == null) {
            return numbers;
        }
        Matcher digits = DIGITS.matcher(text);
        while (digits.find()) {
            numbers.add(normal(digits.group()));
        }
        for (String raw : NOT_WORD.split(text.toLowerCase(Locale.ROOT))) {
            String number = NUMBER_WORDS.get(raw);
            if (number != null) {
                numbers.add(number);
            }
        }
        return numbers;
    }

    /** Whether the text says no, not or never. */
    public static boolean negated(String text) {
        return text != null && NEGATION.matcher(text).find();
    }

    /** The share of {@code words} found in {@code in}; zero when there are no words. */
    public static double share(Set<String> words, Set<String> in) {
        if (words.isEmpty()) {
            return 0;
        }
        long found = words.stream().filter(in::contains).count();
        return (double) found / words.size();
    }

    private static String normal(String digits) {
        String plain = digits.replace(",", "");
        try {
            return new BigDecimal(plain).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException notANumber) {
            return plain;
        }
    }

    /** Drops a plural s and an -ly ending, so "claims" matches "claim" and "monthly" "month". */
    private static String stem(String word) {
        String stem = word;
        if (stem.length() > ADVERB_MIN_LENGTH && stem.endsWith(ADVERB_ENDING)) {
            stem = stem.substring(0, stem.length() - ADVERB_ENDING.length());
        }
        if (stem.length() > MIN_WORD_LENGTH + 1 && stem.endsWith("s") && !stem.endsWith("ss")) {
            stem = stem.substring(0, stem.length() - 1);
        }
        return stem;
    }
}
