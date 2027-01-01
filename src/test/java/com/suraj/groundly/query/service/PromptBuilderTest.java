package com.suraj.groundly.query.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.config.LlmProperties;
import com.suraj.groundly.query.dto.QueryHistoryMessage;
import com.suraj.groundly.query.dto.QueryMode;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.SourceChunk;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PromptBuilderTest {

    @Test
    void buildsPromptWithQuestionAndSources() {
        PromptBuilder builder =
                new PromptBuilder(
                        new LlmProperties(
                                "ollama",
                                "http://localhost:11434",
                                "llama3.1",
                                Duration.ofSeconds(30),
                                0.2,
                                5000));
        UUID documentId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();

        String prompt =
                builder.build(
                        new QueryRequest(
                                "What is the refund rule?",
                                QueryMode.ALL_DOCUMENTS,
                                5,
                                null,
                                true,
                                List.of(
                                        new QueryHistoryMessage(
                                                "user", "We were discussing the policy PDF."))),
                        Citations.number(
                                List.of(
                                        new SourceChunk(
                                                documentId,
                                                chunkId,
                                                1,
                                                "Refunds are allowed within 30 days.",
                                                0.92,
                                                Map.of("pageNumber", 3, "source", "id/policy.pdf")),
                                        new SourceChunk(
                                                documentId,
                                                UUID.randomUUID(),
                                                2,
                                                "Ask the finance team first.",
                                                0.8,
                                                Map.of("pageNumber", 3)),
                                        new SourceChunk(
                                                documentId,
                                                UUID.randomUUID(),
                                                5,
                                                "No page here.",
                                                0.5,
                                                null))));

        assertThat(prompt)
                .contains("What is the refund rule?")
                .contains("We were discussing the policy PDF.")
                .contains("Refunds are allowed within 30 days.")
                .contains(
                        "[1] policy.pdf, page 3\nRefunds are allowed within 30 days.\n"
                                + "Ask the finance team first.\n")
                .contains("[2] document " + documentId + "\nNo page here.")
                .containsOnlyOnce("page 3")
                .contains("square brackets, such as [1]")
                .contains("same language as the question");
    }

    @Test
    void theContextStopsAtItsCharacterLimit() {
        PromptBuilder builder =
                new PromptBuilder(
                        new LlmProperties(
                                "ollama",
                                "http://localhost:11434",
                                "llama3.1",
                                Duration.ofSeconds(30),
                                0.2,
                                30));
        UUID documentId = UUID.randomUUID();
        String prompt =
                builder.build(
                        new QueryRequest("Q?", QueryMode.ALL_DOCUMENTS, 5, null, true, null),
                        Citations.number(
                                List.of(
                                        new SourceChunk(
                                                documentId,
                                                UUID.randomUUID(),
                                                0,
                                                "x".repeat(100),
                                                0.9,
                                                Map.of("pageNumber", 1)),
                                        new SourceChunk(
                                                documentId,
                                                UUID.randomUUID(),
                                                1,
                                                "second",
                                                0.8,
                                                Map.of("pageNumber", 2)))));

        assertThat(prompt).doesNotContain("[2]").doesNotContain("second");
    }
}
