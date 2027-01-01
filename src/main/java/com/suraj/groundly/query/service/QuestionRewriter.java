package com.suraj.groundly.query.service;

import com.suraj.groundly.query.client.llm.LlmClient;
import com.suraj.groundly.query.config.QueryProperties;
import com.suraj.groundly.query.config.QuestionRewriteProperties;
import com.suraj.groundly.query.dto.QueryHistoryMessage;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Picks what to search for. A question with no earlier messages is searched as asked. A follow-up
 * is rewritten by the model into a full question, so "and can I carry them over?" searches for
 * carrying over leave days. If the model is slow, fails or answers with nothing usable, the earlier
 * messages and the question are searched together, as before. A question written in another script,
 * such as Hindi in Devanagari, is also translated into English and both are searched, so it finds
 * passages in English documents as well as in its own language.
 */
@Slf4j
@Component
public class QuestionRewriter {

    static final String REWRITTEN_METRIC = "query.rewrite";
    static final String OUTCOME_TAG = "outcome";
    static final String REWRITTEN = "rewritten";
    static final String FELL_BACK = "fell_back";
    static final String TRANSLATED = "translated";

    private static final String USER_ROLE = "user";
    private static final String ROLE_SEPARATOR = ": ";
    private static final String LINE_BREAK = "\n";
    private static final String QUOTES = "\"'\u201c\u201d";
    private static final String ANSWER_LABEL = "question:";

    private final LlmClient llmClient;
    private final QuestionRewriteProperties properties;
    private final QueryProperties queryProperties;
    private final Counter rewrittenCount;
    private final Counter fellBackCount;
    private final Counter translatedCount;

    public QuestionRewriter(
            LlmClient llmClient,
            QuestionRewriteProperties properties,
            QueryProperties queryProperties,
            MeterRegistry meterRegistry) {
        this.llmClient = llmClient;
        this.properties = properties;
        this.queryProperties = queryProperties;
        this.rewrittenCount = meterRegistry.counter(REWRITTEN_METRIC, OUTCOME_TAG, REWRITTEN);
        this.fellBackCount = meterRegistry.counter(REWRITTEN_METRIC, OUTCOME_TAG, FELL_BACK);
        this.translatedCount = meterRegistry.counter(REWRITTEN_METRIC, OUTCOME_TAG, TRANSLATED);
    }

    public Mono<SearchQuery> searchQuery(String question, List<QueryHistoryMessage> history) {
        return followUp(question, history).flatMap(this::withEnglish);
    }

    private Mono<SearchQuery> withEnglish(SearchQuery query) {
        if (!properties.translateForSearch()
                || QuestionLanguage.nonLatinScript(query.question()).isEmpty()) {
            return Mono.just(query);
        }
        return llmClient
                .translateForSearch(query.question())
                .timeout(properties.timeout())
                .map(QuestionRewriter::clean)
                .filter(this::usableRewrite)
                .filter(english -> QuestionLanguage.nonLatinScript(english).isEmpty())
                .doOnNext(english -> translatedCount.increment())
                .map(
                        english ->
                                new SearchQuery(
                                        english + LINE_BREAK + query.text(),
                                        english + LINE_BREAK + query.question()))
                .onErrorResume(
                        failure -> {
                            log.warn(
                                    "Searching without an English translation; it failed: {}",
                                    failure.toString());
                            return Mono.empty();
                        })
                .defaultIfEmpty(query);
    }

    private Mono<SearchQuery> followUp(String question, List<QueryHistoryMessage> history) {
        List<QueryHistoryMessage> earlier = usable(history);
        if (earlier.isEmpty()) {
            return Mono.just(SearchQuery.of(question));
        }
        SearchQuery combined = new SearchQuery(combined(question, earlier), question);
        if (!properties.enabled()) {
            return Mono.just(combined);
        }
        List<QueryHistoryMessage> recent =
                earlier.subList(
                        Math.max(0, earlier.size() - properties.historyMessages()), earlier.size());
        return llmClient
                .rewriteQuestion(question, recent)
                .timeout(properties.timeout())
                .map(QuestionRewriter::clean)
                .filter(this::usableRewrite)
                .doOnNext(rewrite -> rewrittenCount.increment())
                .map(SearchQuery::of)
                .onErrorResume(
                        failure -> {
                            log.warn(
                                    "Searching with the question as asked; it could not be"
                                            + " rewritten: {}",
                                    failure.toString());
                            return Mono.empty();
                        })
                .switchIfEmpty(Mono.fromSupplier(() -> fallBack(combined)));
    }

    private SearchQuery fallBack(SearchQuery combined) {
        fellBackCount.increment();
        return combined;
    }

    private boolean usableRewrite(String rewrite) {
        return !rewrite.isBlank() && rewrite.length() <= queryProperties.maxQuestionLength();
    }

    static String clean(String answer) {
        String text = answer.strip();
        int firstBreak = text.indexOf('\n');
        if (firstBreak > 0) {
            text = text.substring(0, firstBreak).strip();
        }
        if (text.toLowerCase(Locale.ROOT).startsWith(ANSWER_LABEL)) {
            text = text.substring(ANSWER_LABEL.length()).strip();
        }
        while (!text.isEmpty() && QUOTES.indexOf(text.charAt(0)) >= 0) {
            text = text.substring(1);
        }
        while (!text.isEmpty() && QUOTES.indexOf(text.charAt(text.length() - 1)) >= 0) {
            text = text.substring(0, text.length() - 1);
        }
        return text.strip();
    }

    private static List<QueryHistoryMessage> usable(List<QueryHistoryMessage> history) {
        if (history == null) {
            return List.of();
        }
        return history.stream()
                .filter(message -> message.content() != null && !message.content().isBlank())
                .toList();
    }

    private static String combined(String question, List<QueryHistoryMessage> earlier) {
        StringBuilder query = new StringBuilder();
        earlier.forEach(
                message ->
                        query.append(message.role())
                                .append(ROLE_SEPARATOR)
                                .append(message.content())
                                .append(LINE_BREAK));
        return query.append(USER_ROLE).append(ROLE_SEPARATOR).append(question).toString();
    }
}
