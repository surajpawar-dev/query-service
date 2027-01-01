package com.suraj.groundly.query.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.query.client.embedding.EmbeddingSearchClient;
import com.suraj.groundly.query.client.llm.LlmClient;
import com.suraj.groundly.query.client.rerank.NoOpReranker;
import com.suraj.groundly.query.client.rerank.Reranker;
import com.suraj.groundly.query.config.EmbeddingServiceProperties;
import com.suraj.groundly.query.config.LlmProperties;
import com.suraj.groundly.query.config.QueryProperties;
import com.suraj.groundly.query.config.QuestionRewriteProperties;
import com.suraj.groundly.query.config.RetrievalProperties;
import com.suraj.groundly.query.dto.EmbeddingSearchRequest;
import com.suraj.groundly.query.dto.EmbeddingSearchResponse;
import com.suraj.groundly.query.dto.GroundingLevel;
import com.suraj.groundly.query.dto.QueryHistoryMessage;
import com.suraj.groundly.query.dto.QueryMode;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.grounding.GroundingScorer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class QueryOrchestrationServiceTest {

    private EmbeddingSearchClient embeddingSearchClient;
    private LlmClient llmClient;
    private QueryOrchestrationService service;
    private PromptBuilder promptBuilder;

    @BeforeEach
    void setUp() {
        embeddingSearchClient = org.mockito.Mockito.mock(EmbeddingSearchClient.class);
        llmClient = org.mockito.Mockito.mock(LlmClient.class);
        promptBuilder =
                new PromptBuilder(
                        new LlmProperties(
                                "ollama",
                                "http://localhost:11434",
                                "llama3.1",
                                Duration.ofSeconds(30),
                                0.2,
                                5000));
        when(llmClient.rewriteQuestion(any(), any())).thenReturn(Mono.empty());
        service = service(RetrievalProperties.RerankerProvider.NONE, new NoOpReranker());
    }

    private QueryOrchestrationService service(
            RetrievalProperties.RerankerProvider provider, Reranker reranker) {
        return new QueryOrchestrationService(
                embeddingSearchClient,
                llmClient,
                promptBuilder,
                new EmbeddingServiceProperties("http://localhost:8082", 5, Duration.ofSeconds(30)),
                new QueryProperties(2000, true),
                new RetrievalProperties(
                        "hybrid",
                        new RetrievalProperties.Reranker(
                                provider,
                                "http://localhost:8090",
                                4,
                                40,
                                Duration.ofSeconds(5),
                                true)),
                reranker,
                new QuestionRewriter(
                        llmClient,
                        new QuestionRewriteProperties(true, Duration.ofSeconds(5), 6, true),
                        new QueryProperties(2000, true),
                        new SimpleMeterRegistry()),
                new GroundingScorer());
    }

    @Test
    void generalModeCallsLlmDirectlyWithoutEmbeddingSearch() {
        List<QueryHistoryMessage> history =
                List.of(new QueryHistoryMessage("user", "My name is Suraj."));
        when(llmClient.streamDirectAnswer("What is my name?", history))
                .thenReturn(Flux.just("Paris"));

        Flux<QueryStreamEvent> stream =
                service.stream(
                        new QueryRequest(
                                "What is my name?", QueryMode.GENERAL, null, null, false, history));

        StepVerifier.create(stream)
                .expectNext(QueryStreamEvent.token("Paris"))
                .expectNext(QueryStreamEvent.done())
                .verifyComplete();
        verify(embeddingSearchClient, never()).search(any());
        verify(llmClient).streamDirectAnswer("What is my name?", history);
    }

    @Test
    void documentModeSearchesEmbeddingsBeforeGroundedLlmCall() {
        UUID documentId = UUID.randomUUID();
        SourceChunk source =
                new SourceChunk(
                        documentId,
                        UUID.randomUUID(),
                        1,
                        "Refunds are allowed within 30 days.",
                        0.9,
                        Map.of());
        when(embeddingSearchClient.search(any()))
                .thenReturn(Mono.just(new EmbeddingSearchResponse(List.of(source), "HYBRID")));
        when(llmClient.streamGroundedAnswer(any())).thenReturn(Flux.just("Refunds are allowed."));

        Flux<QueryStreamEvent> stream =
                service.stream(
                        new QueryRequest(
                                "What is the refund rule?",
                                QueryMode.SPECIFIC,
                                8,
                                List.of(documentId),
                                true,
                                List.of(
                                        new QueryHistoryMessage(
                                                "user", "We were discussing store policy."))));

        StepVerifier.create(stream)
                .expectNext(QueryStreamEvent.token("Refunds are allowed."))
                .expectNext(QueryStreamEvent.sources(Citations.number(List.of(source))))
                .expectNextMatches(event -> event.isDone() && event.grounding() != null)
                .verifyComplete();
        ArgumentCaptor<EmbeddingSearchRequest> requestCaptor =
                ArgumentCaptor.forClass(EmbeddingSearchRequest.class);
        verify(embeddingSearchClient).search(requestCaptor.capture());
        EmbeddingSearchRequest sent = requestCaptor.getValue();
        assertThat(sent.documentIds()).containsExactly(documentId);
        assertThat(sent.topK()).isEqualTo(8);
        assertThat(sent.mode()).isEqualTo("hybrid");
        assertThat(sent.keywordQuery()).isEqualTo("What is the refund rule?");
        assertThat(sent.query()).contains("We were discussing store policy.");
        verify(llmClient).streamGroundedAnswer(any());
    }

    @Test
    void rerankerGetsExtraCandidatesAndKeepsTopK() {
        List<SourceChunk> candidates =
                java.util.stream.IntStream.range(0, 12)
                        .mapToObj(
                                i ->
                                        new SourceChunk(
                                                UUID.randomUUID(),
                                                UUID.randomUUID(),
                                                i,
                                                "chunk " + i,
                                                1.0 - i * 0.01,
                                                Map.of()))
                        .toList();
        Reranker reranker = org.mockito.Mockito.mock(Reranker.class);
        when(reranker.rerank("Which chunk?", candidates, 3))
                .thenReturn(
                        Mono.just(
                                List.of(candidates.get(11), candidates.get(4), candidates.get(0))));
        when(embeddingSearchClient.search(any()))
                .thenReturn(Mono.just(new EmbeddingSearchResponse(candidates, "HYBRID")));
        when(llmClient.streamGroundedAnswer(any())).thenReturn(Flux.just("Chunk 11."));
        QueryOrchestrationService reranking =
                service(RetrievalProperties.RerankerProvider.TEI, reranker);

        Flux<QueryStreamEvent> stream =
                reranking.stream(
                        new QueryRequest(
                                "Which chunk?", QueryMode.SPECIFIC, 3, null, true, List.of()));

        StepVerifier.create(stream)
                .expectNext(QueryStreamEvent.token("Chunk 11."))
                .expectNext(
                        QueryStreamEvent.sources(
                                Citations.number(
                                        List.of(
                                                candidates.get(11),
                                                candidates.get(4),
                                                candidates.get(0)))))
                .expectNextMatches(event -> event.isDone() && event.grounding() != null)
                .verifyComplete();
        ArgumentCaptor<EmbeddingSearchRequest> requestCaptor =
                ArgumentCaptor.forClass(EmbeddingSearchRequest.class);
        verify(embeddingSearchClient).search(requestCaptor.capture());
        assertThat(requestCaptor.getValue().topK()).isEqualTo(12);
    }

    @Test
    void aRewrittenFollowUpIsWhatGetsSearchedAndReranked() {
        SourceChunk source =
                new SourceChunk(
                        UUID.randomUUID(), UUID.randomUUID(), 1, "Up to 5 days.", 0.9, Map.of());
        when(llmClient.rewriteQuestion(any(), any()))
                .thenReturn(Mono.just("Can unused leave days be carried over?"));
        when(embeddingSearchClient.search(any()))
                .thenReturn(Mono.just(new EmbeddingSearchResponse(List.of(source), "HYBRID")));
        when(llmClient.streamGroundedAnswer(any())).thenReturn(Flux.just("Up to 5 days."));
        List<QueryHistoryMessage> history =
                List.of(
                        new QueryHistoryMessage("user", "How many leave days do I get?"),
                        new QueryHistoryMessage("assistant", "You get 24 days."));

        StepVerifier.create(
                        service.stream(
                                new QueryRequest(
                                        "Can I carry them over?",
                                        QueryMode.ALL_DOCUMENTS,
                                        5,
                                        null,
                                        false,
                                        history)))
                .expectNext(QueryStreamEvent.token("Up to 5 days."))
                .expectNextMatches(event -> event.isDone() && event.grounding() != null)
                .verifyComplete();

        ArgumentCaptor<EmbeddingSearchRequest> sent =
                ArgumentCaptor.forClass(EmbeddingSearchRequest.class);
        verify(embeddingSearchClient).search(sent.capture());
        assertThat(sent.getValue().query()).isEqualTo("Can unused leave days be carried over?");
        assertThat(sent.getValue().keywordQuery())
                .isEqualTo("Can unused leave days be carried over?");
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(llmClient).streamGroundedAnswer(prompt.capture());
        assertThat(prompt.getValue()).contains("Can I carry them over?");
    }

    @Test
    void passagesUnrelatedToTheQuestionGetAnHonestNotInYourDocumentsWithNoModelCall() {
        SourceChunk unrelated =
                new SourceChunk(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        1,
                        "Travel must be booked through the portal.",
                        0.4,
                        Map.of());
        when(embeddingSearchClient.search(any()))
                .thenReturn(Mono.just(new EmbeddingSearchResponse(List.of(unrelated), "HYBRID")));

        StepVerifier.create(
                        service.stream(
                                new QueryRequest(
                                        "What is the parental leave policy?",
                                        QueryMode.ALL_DOCUMENTS,
                                        5,
                                        null,
                                        true,
                                        List.of())))
                .expectNext(QueryStreamEvent.token(QueryOrchestrationService.NOT_IN_DOCUMENTS))
                .expectNextMatches(QueryStreamEvent::notInDocuments)
                .verifyComplete();
        verify(llmClient, never()).streamGroundedAnswer(any());
    }

    @Test
    void noPassagesAtAllAlsoGetNotInYourDocuments() {
        when(embeddingSearchClient.search(any()))
                .thenReturn(Mono.just(new EmbeddingSearchResponse(List.of(), "HYBRID")));

        StepVerifier.create(
                        service.stream(
                                new QueryRequest(
                                        "Anything?",
                                        QueryMode.ALL_DOCUMENTS,
                                        5,
                                        null,
                                        true,
                                        List.of())))
                .expectNext(QueryStreamEvent.token(QueryOrchestrationService.NOT_IN_DOCUMENTS))
                .expectNextMatches(QueryStreamEvent::notInDocuments)
                .verifyComplete();
    }

    @Test
    void theDoneEventScoresTheWholeStreamedAnswer() {
        SourceChunk source =
                new SourceChunk(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        1,
                        "Employees get 24 days of paid leave each year. Unused days expire in March.",
                        0.9,
                        Map.of());
        when(embeddingSearchClient.search(any()))
                .thenReturn(Mono.just(new EmbeddingSearchResponse(List.of(source), "HYBRID")));
        when(llmClient.streamGroundedAnswer(any()))
                .thenReturn(
                        Flux.just(
                                "Employees get 24 days ",
                                "of paid leave each year [1]. ",
                                "The company also pays for gym memberships and lunch."));

        StepVerifier.create(
                        service.stream(
                                new QueryRequest(
                                        "How much paid leave do employees get?",
                                        QueryMode.ALL_DOCUMENTS,
                                        5,
                                        null,
                                        false,
                                        List.of())))
                .expectNextCount(3)
                .assertNext(
                        done -> {
                            assertThat(done.grounding().checkedSentences()).isEqualTo(2);
                            assertThat(done.grounding().supportedSentences()).isEqualTo(1);
                            assertThat(done.grounding().level()).isEqualTo(GroundingLevel.PARTIAL);
                            assertThat(done.grounding().unsupported())
                                    .containsExactly(
                                            "The company also pays for gym memberships and lunch.");
                        })
                .verifyComplete();
    }
}
