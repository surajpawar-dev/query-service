package com.suraj.groundly.query.slack;

import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.GroundingLevel;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.platform.error.ApplicationException;
import com.suraj.groundly.query.service.Citations;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds the Slack messages: the answer in Slack's own formatting with its citations, the grounding
 * score and the passages it came from, plus the short replies for help and for failures.
 */
public final class SlackMessages {

    static final String TEXT = "text";
    static final String BLOCKS = "blocks";
    static final String TYPE = "type";
    static final String RESPONSE_TYPE = "response_type";
    static final String IN_CHANNEL = "in_channel";
    static final String EPHEMERAL = "ephemeral";
    static final String REPLACE_ORIGINAL = "replace_original";

    private static final String SECTION = "section";
    private static final String CONTEXT = "context";
    private static final String MRKDWN = "mrkdwn";
    private static final String ELEMENTS = "elements";

    /** Slack takes up to 3,000 characters in one section; a little is kept in hand. */
    static final int SECTION_LIMIT = 2900;

    /** Slack shows up to 50 blocks; long answers are cut well before that. */
    private static final int MAX_ANSWER_SECTIONS = 8;

    private static final int MAX_SOURCES = 8;
    private static final int PASSAGE_PREVIEW = 160;
    private static final String ELLIPSIS = "\u2026";
    private static final String BULLET = "\u2022 ";
    private static final String SEPARATOR = "  \u00b7  ";

    static final String HELP =
            "Ask a question about your documents, like `/groundly How many days of leave do I"
                    + " get?`";
    static final String WORKING = "Looking in your documents\u2026";
    static final String BUSY = "I'm answering a lot of questions right now. Try again in a minute.";
    static final String FAILED = "I couldn't answer that just now. Try again in a minute.";
    static final String TIMED_OUT = "That took too long to answer. Try again in a minute.";
    static final String LIMIT_REACHED =
            "The account the Slack app answers from has asked all the questions it can today."
                    + " Try again tomorrow.";
    static final String TOO_LONG = "That question is too long. Keep it under 2,000 characters.";
    static final String SETUP_PROBLEM =
            "The Slack app can't sign in to Groundly. Ask whoever set it up to check its API key.";
    static final String NO_ANSWER = "I couldn't find anything to say about that.";

    private static final Map<GroundingLevel, String> LEVELS =
            Map.of(
                    GroundingLevel.STRONG, ":large_green_circle: Backed by your documents",
                    GroundingLevel.PARTIAL, ":large_yellow_circle: Partly backed",
                    GroundingLevel.WEAK, ":red_circle: Weakly backed",
                    GroundingLevel.NOT_FOUND, ":white_circle: Not in your documents");

    private static final Pattern LINK =
            Pattern.compile("\\[([^\\]\\n]+)]\\((https?://[^)\\s]+)\\)");
    private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*|__(.+?)__");
    private static final Pattern ITALIC =
            Pattern.compile("(?<![*\\w])\\*(?!\\s)([^*\\n]+?)\\*(?!\\w)");
    private static final Pattern HEADING = Pattern.compile("(?m)^#{1,6}\\s+(.+?)\\s*#*$");
    private static final Pattern BULLET_LINE = Pattern.compile("(?m)^(\\s*)[-*+]\\s+");
    private static final Pattern STRIKE = Pattern.compile("~~(.+?)~~");
    private static final String BOLD_MARK = "\u0001";

    private SlackMessages() {}

    /** The answer, with the question above it when Slack doesn't show the question itself. */
    public static Map<String, Object> answer(
            SlackAnswer answer, String question, boolean showQuestion, String appUrl) {
        List<Map<String, Object>> blocks = new ArrayList<>();
        if (showQuestion) {
            blocks.add(section("> " + escape(question.strip().replace("\n", " "))));
        }
        String text = answer.text().isBlank() ? NO_ANSWER : toMrkdwn(answer.text());
        List<String> parts = split(text);
        for (int index = 0; index < Math.min(parts.size(), MAX_ANSWER_SECTIONS); index++) {
            blocks.add(section(parts.get(index)));
        }
        String sources = sourcesOf(answer.sources());
        if (!sources.isEmpty()) {
            blocks.add(section(sources));
        }
        List<String> footer = new ArrayList<>();
        String grounding = groundingLine(answer.grounding());
        if (!grounding.isEmpty()) {
            footer.add(grounding);
        }
        if (appUrl != null && !appUrl.isBlank()) {
            footer.add("<" + appUrl.strip() + "|Open Groundly>");
        }
        if (!footer.isEmpty()) {
            blocks.add(context(String.join(SEPARATOR, footer)));
        }
        Map<String, Object> message = new LinkedHashMap<>();
        message.put(TEXT, fallback(answer));
        message.put(BLOCKS, blocks);
        return message;
    }

    /** A short note in place of an answer. */
    public static Map<String, Object> note(String text) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put(TEXT, text);
        return message;
    }

    /** What to tell people when an answer failed, without any detail of the failure itself. */
    public static String failureOf(Throwable failure) {
        Throwable cause = failure;
        while (cause != null) {
            if (cause instanceof TimeoutException) {
                return TIMED_OUT;
            }
            if (cause instanceof SlackSetupException) {
                return SETUP_PROBLEM;
            }
            if (cause instanceof ApplicationException known) {
                if (known.errorCode() == ErrorCode.QUESTION_LIMIT_REACHED) {
                    return LIMIT_REACHED;
                }
                if (known.errorCode() == ErrorCode.QUESTION_TOO_LONG) {
                    return TOO_LONG;
                }
            }
            cause = cause.getCause() == cause ? null : cause.getCause();
        }
        return FAILED;
    }

    /**
     * Markdown from the model in Slack's own formatting, with Slack's special characters escaped.
     */
    static String toMrkdwn(String markdown) {
        String text = escape(markdown.replace("\r\n", "\n"));
        text =
                LINK.matcher(text)
                        .replaceAll(
                                match ->
                                        Matcher.quoteReplacement(
                                                "<" + match.group(2) + "|" + match.group(1) + ">"));
        text =
                HEADING.matcher(text)
                        .replaceAll(
                                match ->
                                        Matcher.quoteReplacement(
                                                BOLD_MARK + match.group(1) + BOLD_MARK));
        text =
                BOLD.matcher(text)
                        .replaceAll(
                                match ->
                                        Matcher.quoteReplacement(
                                                BOLD_MARK
                                                        + (match.group(1) != null
                                                                ? match.group(1)
                                                                : match.group(2))
                                                        + BOLD_MARK));
        text =
                BULLET_LINE
                        .matcher(text)
                        .replaceAll(match -> Matcher.quoteReplacement(match.group(1) + BULLET));
        text =
                ITALIC.matcher(text)
                        .replaceAll(match -> Matcher.quoteReplacement("_" + match.group(1) + "_"));
        text =
                STRIKE.matcher(text)
                        .replaceAll(match -> Matcher.quoteReplacement("~" + match.group(1) + "~"));
        return text.replace(BOLD_MARK, "*").strip();
    }

    /** Slack reads {@code &}, {@code <} and {@code >} as markup, so they are escaped. */
    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** The answer in pieces that fit one section each, broken between paragraphs where it can. */
    static List<String> split(String text) {
        List<String> parts = new ArrayList<>();
        String rest = text;
        while (rest.length() > SECTION_LIMIT) {
            int cut = rest.lastIndexOf("\n\n", SECTION_LIMIT);
            if (cut <= 0) {
                cut = rest.lastIndexOf('\n', SECTION_LIMIT);
            }
            if (cut <= 0) {
                cut = rest.lastIndexOf(' ', SECTION_LIMIT);
            }
            if (cut <= 0) {
                cut = SECTION_LIMIT;
            }
            parts.add(rest.substring(0, cut).strip());
            rest = rest.substring(cut).strip();
        }
        if (!rest.isEmpty()) {
            parts.add(rest);
        }
        return parts;
    }

    /** One line for each cited file and page, with the start of the passage. */
    static String sourcesOf(List<SourceChunk> sources) {
        if (sources.isEmpty()) {
            return "";
        }
        StringBuilder lines = new StringBuilder("*Sources*");
        int shown = 0;
        for (Map.Entry<Integer, List<SourceChunk>> cited :
                Citations.byCitation(sources).entrySet()) {
            if (shown == MAX_SOURCES) {
                break;
            }
            SourceChunk first = cited.getValue().get(0);
            Object page = Citations.pageOf(first);
            lines.append("\n*[")
                    .append(cited.getKey() == 0 ? shown + 1 : cited.getKey())
                    .append("]* ")
                    .append(escape(Citations.fileNameOf(first)));
            if (page != null) {
                lines.append(", page ").append(page);
            }
            String passage = preview(first.content());
            if (!passage.isEmpty()) {
                lines.append("\n      _").append(escape(passage)).append('_');
            }
            shown++;
        }
        return lines.toString();
    }

    /** How well the documents back the answer, such as "Backed by your documents · 92/100". */
    static String groundingLine(Grounding grounding) {
        if (grounding == null || !LEVELS.containsKey(grounding.level())) {
            return "";
        }
        StringBuilder line = new StringBuilder(LEVELS.get(grounding.level()));
        if (grounding.score() != null && grounding.level() != GroundingLevel.NOT_FOUND) {
            line.append(SEPARATOR).append(grounding.score()).append("/100");
        }
        if (grounding.checkedSentences() > 0) {
            line.append(SEPARATOR)
                    .append(grounding.supportedSentences())
                    .append(" of ")
                    .append(grounding.checkedSentences())
                    .append(grounding.checkedSentences() == 1 ? " sentence" : " sentences")
                    .append(" found in the sources");
        }
        return line.toString();
    }

    private static String preview(String passage) {
        if (passage == null) {
            return "";
        }
        String flat = passage.replaceAll("\\s+", " ").strip().replace("_", " ");
        if (flat.length() <= PASSAGE_PREVIEW) {
            return flat;
        }
        int cut = flat.lastIndexOf(' ', PASSAGE_PREVIEW);
        return flat.substring(0, cut > 0 ? cut : PASSAGE_PREVIEW) + ELLIPSIS;
    }

    /** Plain text for notifications and for apps that don't show blocks. */
    private static String fallback(SlackAnswer answer) {
        String text =
                answer.text().isBlank()
                        ? NO_ANSWER
                        : answer.text().replace("**", "").replaceAll("\\s+", " ").strip();
        return text.length() <= SECTION_LIMIT ? text : text.substring(0, SECTION_LIMIT) + ELLIPSIS;
    }

    private static Map<String, Object> section(String mrkdwn) {
        return Map.of(TYPE, SECTION, TEXT, Map.of(TYPE, MRKDWN, TEXT, mrkdwn));
    }

    private static Map<String, Object> context(String mrkdwn) {
        return Map.of(TYPE, CONTEXT, ELEMENTS, List.of(Map.of(TYPE, MRKDWN, TEXT, mrkdwn)));
    }
}
