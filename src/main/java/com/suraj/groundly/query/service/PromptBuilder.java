package com.suraj.groundly.query.service;

import com.suraj.groundly.query.config.LlmProperties;
import com.suraj.groundly.query.dto.QueryHistoryMessage;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class PromptBuilder {

    private final LlmProperties properties;

    public PromptBuilder(LlmProperties properties) {
        this.properties = properties;
    }

    public String build(QueryRequest request, List<SourceChunk> numberedSources) {
        String history = formatHistory(request.history());
        StringBuilder context = new StringBuilder();
        int remainingCharacters = properties.maxContextCharacters();

        for (Map.Entry<Integer, List<SourceChunk>> group :
                Citations.byCitation(numberedSources).entrySet()) {
            if (remainingCharacters <= 0) {
                break;
            }
            String block = citationBlock(group.getKey(), group.getValue());
            String boundedBlock =
                    block.length() <= remainingCharacters
                            ? block
                            : block.substring(0, remainingCharacters);
            context.append(boundedBlock);
            remainingCharacters -= boundedBlock.length();
        }

        return """
                Use the context below to answer the question.

                Rules:
                - Answer only from the context.
                - If the context is not enough, say it is not in the documents. Do not guess.
                - Keep the answer direct and useful.
                - After each statement, put the number of the source it comes from in square \
                brackets, such as [1] or [1][3]. Use only the numbers given in the context.
                - %s

                Context:
                %s
                Conversation history:
                %s

                Question:
                %s
                """
                .formatted(
                        QuestionLanguage.answerRule(request.question()),
                        context,
                        history,
                        request.question());
    }

    private static String citationBlock(int citation, List<SourceChunk> passages) {
        SourceChunk first = passages.get(0);
        Object page = Citations.pageOf(first);
        StringBuilder block =
                new StringBuilder()
                        .append('[')
                        .append(citation)
                        .append("] ")
                        .append(Citations.fileNameOf(first));
        if (page != null) {
            block.append(", page ").append(page);
        }
        block.append('\n');
        for (SourceChunk passage : passages) {
            block.append(passage.content()).append('\n');
        }
        return block.append('\n').toString();
    }

    private String formatHistory(List<QueryHistoryMessage> history) {
        if (history == null || history.isEmpty()) {
            return "No previous messages.";
        }

        StringBuilder builder = new StringBuilder();
        for (QueryHistoryMessage message : history) {
            if (message.content() == null || message.content().isBlank()) {
                continue;
            }
            builder.append(message.role()).append(": ").append(message.content()).append("\n");
        }
        return builder.isEmpty() ? "No previous messages." : builder.toString();
    }
}
