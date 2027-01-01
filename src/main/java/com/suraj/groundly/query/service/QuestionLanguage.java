package com.suraj.groundly.query.service;

import java.lang.Character.UnicodeScript;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * Works out which writing system a question uses, so the answer can be asked for in the same
 * language. The script is read from the letters alone: a question in Devanagari is answered in
 * Devanagari, one in Arabic letters in Arabic letters. Latin-script questions are left to the
 * model, which tells English, Spanish or Hindi written in English letters apart better than a word
 * list.
 */
public final class QuestionLanguage {

    /** Below this share of letters, a script is a stray word, not the language of the question. */
    private static final double MAIN_SCRIPT_SHARE = 0.3;

    private static final Map<UnicodeScript, String> SCRIPT_NAMES = scriptNames();

    private QuestionLanguage() {}

    /**
     * The name of the script the question is mainly written in, such as "Devanagari", when that is
     * not the Latin alphabet. Empty for Latin-script questions and for ones with no letters.
     */
    public static Optional<String> nonLatinScript(String question) {
        if (question == null || question.isBlank()) {
            return Optional.empty();
        }
        Map<UnicodeScript, Integer> letters = new EnumMap<>(UnicodeScript.class);
        int total = 0;
        for (int i = 0; i < question.length(); ) {
            int codePoint = question.codePointAt(i);
            i += Character.charCount(codePoint);
            if (!Character.isLetter(codePoint)) {
                continue;
            }
            letters.merge(UnicodeScript.of(codePoint), 1, Integer::sum);
            total++;
        }
        if (total == 0) {
            return Optional.empty();
        }
        int all = total;
        return letters.entrySet().stream()
                .filter(entry -> entry.getKey() != UnicodeScript.LATIN)
                .filter(entry -> entry.getValue() >= all * MAIN_SCRIPT_SHARE)
                .max(Map.Entry.comparingByValue())
                .map(entry -> nameOf(entry.getKey()));
    }

    /**
     * One line for the model: answer in the question's language, and in its script if not Latin.
     */
    public static String answerRule(String question) {
        return nonLatinScript(question)
                .map(
                        script ->
                                "Write the whole answer in the same language as the question,"
                                        + " using "
                                        + script
                                        + " script, even when the context is in another language.")
                .orElse(
                        "Write the answer in the same language as the question, even when the"
                                + " context is in another language. If the question mixes"
                                + " languages, such as Hindi written in English letters, answer"
                                + " the same way.");
    }

    private static String nameOf(UnicodeScript script) {
        String known = SCRIPT_NAMES.get(script);
        if (known != null) {
            return known;
        }
        String name = script.name().replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static Map<UnicodeScript, String> scriptNames() {
        Map<UnicodeScript, String> names = new EnumMap<>(UnicodeScript.class);
        names.put(UnicodeScript.HAN, "Chinese characters");
        names.put(UnicodeScript.HIRAGANA, "Japanese");
        names.put(UnicodeScript.KATAKANA, "Japanese");
        names.put(UnicodeScript.HANGUL, "Korean Hangul");
        return names;
    }
}
