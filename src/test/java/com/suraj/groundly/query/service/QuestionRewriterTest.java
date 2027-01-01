package com.suraj.groundly.query.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.suraj.groundly.query.client.llm.LlmClient;
import com.suraj.groundly.query.config.QueryProperties;
import com.suraj.groundly.query.config.QuestionRewriteProperties;
import com.suraj.groundly.query.dto.QueryHistoryMessage;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class QuestionRewriterTest {

    private static final String FOLLOW_UP = "Can I carry them over?";
    private static final List<QueryHistoryMessage> HISTORY =
            List.of(
                    new QueryHistoryMessage("user", "How many leave days do I get?"),
                    new QueryHistoryMessage("assistant", "You get 24 days."));
    private static final String COMBINED =
            "user: How many leave days do I get?\nassistant: You get 24 days.\nuser: " + FOLLOW_UP;

    private final LlmClient llm = mock(LlmClient.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    @Test
    void aFirstQuestionIsSearchedAsAsked() {
        StepVerifier.create(rewriter(true, 6).searchQuery("What is due?", List.of()))
                .expectNext(SearchQuery.of("What is due?"))
                .verifyComplete();
        StepVerifier.create(
                        rewriter(true, 6)
                                .searchQuery(
                                        "What is due?",
                                        List.of(new QueryHistoryMessage("user", " "))))
                .expectNext(SearchQuery.of("What is due?"))
                .verifyComplete();
        verifyNoInteractions(llm);
    }

    @Test
    void aFollowUpIsRewrittenIntoOneQuestion() {
        when(llm.rewriteQuestion(eq(FOLLOW_UP), any()))
                .thenReturn(Mono.just("  Question: \"Can unused leave days be carried over?\"\n"));

        StepVerifier.create(rewriter(true, 6).searchQuery(FOLLOW_UP, HISTORY))
                .expectNext(SearchQuery.of("Can unused leave days be carried over?"))
                .verifyComplete();
        assertThat(count(QuestionRewriter.REWRITTEN)).isEqualTo(1.0);
    }

    @Test
    void onlyTheLatestEarlierMessagesAreSent() {
        when(llm.rewriteQuestion(any(), any())).thenReturn(Mono.just("Full question?"));

        rewriter(true, 1).searchQuery(FOLLOW_UP, HISTORY).block();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<QueryHistoryMessage>> sent = ArgumentCaptor.forClass(List.class);
        verify(llm).rewriteQuestion(eq(FOLLOW_UP), sent.capture());
        assertThat(sent.getValue()).containsExactly(HISTORY.get(1));
    }

    @Test
    void aFailedSlowOrUnusableRewriteSearchesTheConversationAsBefore() {
        SearchQuery fallBack = new SearchQuery(COMBINED, FOLLOW_UP);

        when(llm.rewriteQuestion(any(), any())).thenReturn(Mono.error(new IllegalStateException()));
        StepVerifier.create(rewriter(true, 6).searchQuery(FOLLOW_UP, HISTORY))
                .expectNext(fallBack)
                .verifyComplete();

        when(llm.rewriteQuestion(any(), any())).thenReturn(Mono.just("\"\""));
        StepVerifier.create(rewriter(true, 6).searchQuery(FOLLOW_UP, HISTORY))
                .expectNext(fallBack)
                .verifyComplete();

        when(llm.rewriteQuestion(any(), any())).thenReturn(Mono.just("x".repeat(2001)));
        StepVerifier.create(rewriter(true, 6).searchQuery(FOLLOW_UP, HISTORY))
                .expectNext(fallBack)
                .verifyComplete();

        when(llm.rewriteQuestion(any(), any())).thenReturn(Mono.never());
        StepVerifier.withVirtualTime(() -> rewriter(true, 6).searchQuery(FOLLOW_UP, HISTORY))
                .thenAwait(Duration.ofSeconds(6))
                .expectNext(fallBack)
                .verifyComplete();

        assertThat(count(QuestionRewriter.FELL_BACK)).isEqualTo(4.0);
    }

    @Test
    void aQuestionInAnotherScriptIsAlsoSearchedInEnglish() {
        String hindi = "छुट्टी के कितने दिन मिलते हैं?";
        when(llm.translateForSearch(hindi))
                .thenReturn(Mono.just("How many leave days do I get?\n"));

        StepVerifier.create(rewriter(true, 6).searchQuery(hindi, List.of()))
                .expectNext(
                        new SearchQuery(
                                "How many leave days do I get?\n" + hindi,
                                "How many leave days do I get?\n" + hindi))
                .verifyComplete();
        assertThat(count(QuestionRewriter.TRANSLATED)).isEqualTo(1.0);
    }

    @Test
    void aFailedOrUntranslatedAnswerLeavesTheQuestionAsAsked() {
        String hindi = "छुट्टी के कितने दिन मिलते हैं?";
        when(llm.translateForSearch(hindi))
                .thenReturn(Mono.error(new IllegalStateException("down")))
                .thenReturn(Mono.just(hindi));

        StepVerifier.create(rewriter(true, 6).searchQuery(hindi, List.of()))
                .expectNext(SearchQuery.of(hindi))
                .verifyComplete();
        StepVerifier.create(rewriter(true, 6).searchQuery(hindi, List.of()))
                .expectNext(SearchQuery.of(hindi))
                .verifyComplete();
        assertThat(count(QuestionRewriter.TRANSLATED)).isZero();
    }

    @Test
    void latinScriptQuestionsAreNotTranslated() {
        StepVerifier.create(rewriter(true, 6).searchQuery("¿Cuántos días de permiso?", List.of()))
                .expectNext(SearchQuery.of("¿Cuántos días de permiso?"))
                .verifyComplete();
        verifyNoInteractions(llm);
    }

    @Test
    void withRewritingOffTheConversationIsSearchedAsBefore() {
        StepVerifier.create(rewriter(false, 6).searchQuery(FOLLOW_UP, HISTORY))
                .expectNext(new SearchQuery(COMBINED, FOLLOW_UP))
                .verifyComplete();
        verifyNoInteractions(llm);
    }

    private QuestionRewriter rewriter(boolean enabled, int historyMessages) {
        return new QuestionRewriter(
                llm,
                new QuestionRewriteProperties(
                        enabled, Duration.ofSeconds(5), historyMessages, true),
                new QueryProperties(2000, true),
                meters);
    }

    private double count(String outcome) {
        return meters.counter(
                        QuestionRewriter.REWRITTEN_METRIC, QuestionRewriter.OUTCOME_TAG, outcome)
                .count();
    }
}
