package com.suraj.groundly.query.client.rerank;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import reactor.test.StepVerifier;

class TermMatchRerankerTest {

    private final TermMatchReranker reranker = new TermMatchReranker();

    @Test
    void theChunkThatHoldsTheQuestionsWordsComesFirst() {
        SourceChunk welcome = chunk("Welcome to the company. This page explains who we are.", 0.9);
        SourceChunk lunch = chunk("Lunch is served at noon in the canteen.", 0.8);
        SourceChunk expenses =
                chunk("Expenses are paid monthly once your manager approves them.", 0.7);

        StepVerifier.create(
                        reranker.rerank(
                                "How are expenses paid?", List.of(welcome, lunch, expenses), 2))
                .assertNext(
                        ranked -> {
                            assertThat(ranked).hasSize(2);
                            assertThat(ranked.get(0).content()).startsWith("Expenses");
                            assertThat(ranked.get(0).metadata())
                                    .containsEntry(TeiReranker.RETRIEVAL_SCORE_KEY, 0.7);
                            assertThat(ranked.get(0).score()).isGreaterThan(ranked.get(1).score());
                        })
                .verifyComplete();
    }

    @Test
    void wordsSideBySideCountForMoreThanScatteredWords() {
        SourceChunk scattered = chunk("Work from the office. Remote access needs a token.", 0.9);
        SourceChunk together = chunk("Remote work is allowed two days each week.", 0.9);

        StepVerifier.create(reranker.rerank("remote work days", List.of(scattered, together), 2))
                .assertNext(ranked -> assertThat(ranked.get(0)).isSameAs(rankedFirst(ranked)))
                .verifyComplete();
        StepVerifier.create(reranker.rerank("remote work days", List.of(scattered, together), 1))
                .assertNext(ranked -> assertThat(ranked.get(0).content()).contains("two days"))
                .verifyComplete();
    }

    @Test
    void equalScoresKeepTheSearchOrder() {
        SourceChunk first = chunk("alpha", 0.9);
        SourceChunk second = chunk("alpha", 0.8);

        StepVerifier.create(reranker.rerank("alpha", List.of(first, second), 2))
                .assertNext(
                        ranked ->
                                assertThat(ranked)
                                        .extracting(SourceChunk::chunkId)
                                        .containsExactly(first.chunkId(), second.chunkId()))
                .verifyComplete();
    }

    @Test
    void aQuestionOfOnlyCommonWordsKeepsTheSearchOrder() {
        List<SourceChunk> found = List.of(chunk("one", 0.9), chunk("two", 0.8), chunk("x", 0.1));

        StepVerifier.create(reranker.rerank("what is it?", found, 2))
                .assertNext(
                        ranked -> assertThat(ranked).containsExactly(found.get(0), found.get(1)))
                .verifyComplete();
        StepVerifier.create(reranker.rerank("expenses", found.subList(0, 1), 5))
                .assertNext(ranked -> assertThat(ranked).containsExactly(found.get(0)))
                .verifyComplete();
        StepVerifier.create(reranker.rerank("", found, 5))
                .assertNext(ranked -> assertThat(ranked).isEqualTo(found))
                .verifyComplete();
    }

    @Test
    void aChunkWithoutTextOrMetadataStillGetsAScore() {
        SourceChunk empty =
                new SourceChunk(UUID.randomUUID(), UUID.randomUUID(), 0, null, 0.5, null);
        SourceChunk match = chunk("refund policy", 0.4);

        StepVerifier.create(reranker.rerank("refund", List.of(empty, match), 2))
                .assertNext(
                        ranked -> {
                            assertThat(ranked.get(0))
                                    .extracting(SourceChunk::content)
                                    .isEqualTo("refund policy");
                            assertThat(ranked.get(1).metadata())
                                    .containsEntry(TeiReranker.RETRIEVAL_SCORE_KEY, 0.5);
                        })
                .verifyComplete();
    }

    @Test
    void wordsAreCutToSimpleStems() {
        assertThat(TermMatchReranker.words("The Expenses, PAID; meetings and approved"))
                .containsExactly("expens", "paid", "meet", "approv");
        assertThat(TermMatchReranker.stem("expense")).isEqualTo("expens");
        assertThat(TermMatchReranker.stem("approving")).isEqualTo("approv");
        assertThat(TermMatchReranker.stem("days")).isEqualTo("day");
        assertThat(TermMatchReranker.stem("class")).isEqualTo("class");
        assertThat(TermMatchReranker.stem("used")).isEqualTo("used");
        assertThat(TermMatchReranker.words(null)).isEmpty();
    }

    private static SourceChunk rankedFirst(List<SourceChunk> ranked) {
        return ranked.get(0);
    }

    private static SourceChunk chunk(String content, double score) {
        return new SourceChunk(
                UUID.randomUUID(), UUID.randomUUID(), 0, content, score, Map.of("pageNumber", 1));
    }
}
