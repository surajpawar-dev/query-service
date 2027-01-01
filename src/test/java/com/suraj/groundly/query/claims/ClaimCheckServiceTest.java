package com.suraj.groundly.query.claims;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.query.client.embedding.EmbeddingSearchClient;
import com.suraj.groundly.query.config.RetrievalProperties;
import com.suraj.groundly.query.dto.EmbeddingSearchRequest;
import com.suraj.groundly.query.dto.EmbeddingSearchResponse;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ClaimCheckServiceTest {

    private static final SourceChunk EXPENSES =
            new SourceChunk(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    0,
                    "Expenses are paid monthly. Taxi fares are not reimbursed.",
                    0.7,
                    Map.of("source", "uploads/expenses.html"));

    private EmbeddingSearchClient search;
    private ClaimCheckService service;

    @BeforeEach
    void setUp() {
        search = mock(EmbeddingSearchClient.class);
        when(search.search(any()))
                .thenReturn(Mono.just(new EmbeddingSearchResponse(List.of(EXPENSES), "hybrid")));
        service =
                new ClaimCheckService(
                        search,
                        new RetrievalProperties(
                                "HYBRID",
                                new RetrievalProperties.Reranker(
                                        RetrievalProperties.RerankerProvider.NONE,
                                        null,
                                        4,
                                        40,
                                        Duration.ofSeconds(5),
                                        true)),
                        new ClaimChecker());
    }

    @Test
    void everySentenceGetsAVerdictInOrder() {
        StepVerifier.create(
                        service.check(
                                new ClaimCheckRequest(
                                        "Hi team. Expenses are paid every month. Taxi fares are"
                                                + " reimbursed. The gym opens at six.",
                                        null)))
                .assertNext(
                        response -> {
                            assertThat(response.claims())
                                    .extracting(ClaimResult::verdict)
                                    .containsExactly(
                                            ClaimVerdict.NOT_CHECKED,
                                            ClaimVerdict.SUPPORTED,
                                            ClaimVerdict.CONTRADICTED,
                                            ClaimVerdict.NOT_FOUND);
                            assertThat(response.claims())
                                    .extracting(ClaimResult::index)
                                    .containsExactly(0, 1, 2, 3);
                            assertThat(response.supported()).isEqualTo(1);
                            assertThat(response.contradicted()).isEqualTo(1);
                            assertThat(response.notFound()).isEqualTo(1);
                            assertThat(response.notChecked()).isEqualTo(1);
                        })
                .verifyComplete();
    }

    @Test
    void eachSentenceIsSearchedOnItsOwnWithinThePickedDocuments() {
        UUID picked = UUID.randomUUID();
        service.check(new ClaimCheckRequest("Taxi fares are reimbursed.", List.of(picked))).block();

        ArgumentCaptor<EmbeddingSearchRequest> sent =
                ArgumentCaptor.forClass(EmbeddingSearchRequest.class);
        verify(search).search(sent.capture());
        assertThat(sent.getValue().query()).isEqualTo("Taxi fares are reimbursed.");
        assertThat(sent.getValue().keywordQuery()).isEqualTo("Taxi fares are reimbursed.");
        assertThat(sent.getValue().documentIds()).containsExactly(picked);
        assertThat(sent.getValue().mode()).isEqualTo("hybrid");
        assertThat(sent.getValue().topK()).isEqualTo(ClaimCheckService.PASSAGES_PER_CLAIM);
    }

    @Test
    void aGreetingIsNotSearched() {
        service.check(new ClaimCheckRequest("Thanks!", null)).block();

        verify(search, never()).search(any());
    }

    @Test
    void tooManySentencesAreRefused() {
        String text = "Expenses are paid monthly. ".repeat(ClaimCheckService.MAX_SENTENCES + 1);

        StepVerifier.create(service.check(new ClaimCheckRequest(text, null)))
                .expectErrorMatches(
                        error ->
                                error instanceof QueryException query
                                        && query.errorCode() == ErrorCode.TOO_MANY_CLAIMS)
                .verify();
        verify(search, never()).search(any());
    }

    @Test
    void textWithNoSentencesIsRefused() {
        StepVerifier.create(service.check(new ClaimCheckRequest("```\ncode\n```", null)))
                .expectErrorMatches(
                        error ->
                                error instanceof QueryException query
                                        && query.errorCode() == ErrorCode.NOTHING_TO_CHECK)
                .verify();
    }
}
