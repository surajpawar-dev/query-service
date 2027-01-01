package com.suraj.groundly.query.client.llm;

import com.suraj.groundly.query.common.ResilienceNames;
import com.suraj.groundly.query.config.LlmProperties;
import com.suraj.groundly.query.dto.QueryHistoryMessage;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import com.suraj.groundly.query.platform.error.ApplicationException;
import com.suraj.groundly.query.platform.resilience.ReactiveResilience;
import com.suraj.groundly.query.service.QuestionLanguage;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Component
public class OllamaChatClient implements LlmClient {

    private static final String CHAT = "/api/chat";
    private static final String ROLE_SYSTEM = "system";
    private static final String ROLE_USER = "user";
    private static final String ROLE_ASSISTANT = "assistant";
    private static final String GROUNDED_INSTRUCTIONS =
            "You answer using only the supplied context. If the context is insufficient, say that"
                    + " clearly. Answer in the language the question is asked in.";
    private static final String GENERAL_INSTRUCTIONS =
            "You are a helpful assistant. Use the conversation history when it is relevant. Keep"
                    + " answers direct and useful. ";
    private static final String REWRITE_INSTRUCTIONS =
            "Rewrite the last question so it can be understood without the conversation. Keep its"
                    + " meaning, name what words like it, they or that refer to, and do not answer"
                    + " it. Reply with the rewritten question only.";
    private static final String TRANSLATE_INSTRUCTIONS =
            "Translate the question into English so it can be used to search English documents."
                    + " Keep names, numbers and codes as they are, and do not answer it. Reply with"
                    + " the English question only.";
    private static final double REWRITE_TEMPERATURE = 0.0;

    private final WebClient webClient;
    private final LlmProperties properties;
    private final Duration requestTimeout;
    private final ReactiveResilience resilience;

    public OllamaChatClient(
            WebClient.Builder webClientBuilder,
            LlmProperties properties,
            ReactiveResilience resilience) {
        this.resilience = resilience;
        this.webClient = webClientBuilder.clone().baseUrl(properties.baseUrl()).build();
        this.properties = properties;
        this.requestTimeout = properties.requestTimeout();
    }

    @Override
    public Flux<String> streamGroundedAnswer(String prompt) {
        return streamAnswer(GROUNDED_INSTRUCTIONS, prompt);
    }

    @Override
    public Flux<String> streamDirectAnswer(String question, List<QueryHistoryMessage> history) {
        return streamAnswer(
                GENERAL_INSTRUCTIONS + QuestionLanguage.answerRule(question), history, question);
    }

    @Override
    public Mono<String> rewriteQuestion(String question, List<QueryHistoryMessage> history) {
        return streamAnswer(REWRITE_INSTRUCTIONS, history, question, REWRITE_TEMPERATURE)
                .collect(StringBuilder::new, StringBuilder::append)
                .map(StringBuilder::toString);
    }

    @Override
    public Mono<String> translateForSearch(String question) {
        return streamAnswer(TRANSLATE_INSTRUCTIONS, List.of(), question, REWRITE_TEMPERATURE)
                .collect(StringBuilder::new, StringBuilder::append)
                .map(StringBuilder::toString);
    }

    private Flux<String> streamAnswer(String systemMessage, String userMessage) {
        return streamAnswer(systemMessage, List.of(), userMessage);
    }

    private Flux<String> streamAnswer(
            String systemMessage, List<QueryHistoryMessage> history, String userMessage) {
        return streamAnswer(systemMessage, history, userMessage, properties.temperature());
    }

    private Flux<String> streamAnswer(
            String systemMessage,
            List<QueryHistoryMessage> history,
            String userMessage,
            double temperature) {
        List<OllamaMessage> messages = new ArrayList<>();
        messages.add(new OllamaMessage(ROLE_SYSTEM, systemMessage));
        if (history != null) {
            history.stream()
                    .filter(message -> message.content() != null && !message.content().isBlank())
                    .filter(
                            message ->
                                    ROLE_USER.equals(message.role())
                                            || ROLE_ASSISTANT.equals(message.role()))
                    .map(message -> new OllamaMessage(message.role(), message.content()))
                    .forEach(messages::add);
        }
        messages.add(new OllamaMessage(ROLE_USER, userMessage));

        OllamaChatRequest request =
                new OllamaChatRequest(
                        properties.model(), messages, true, new OllamaOptions(temperature));

        Flux<OllamaChatStreamResponse> call =
                webClient
                        .post()
                        .uri(CHAT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_NDJSON, MediaType.APPLICATION_JSON)
                        .bodyValue(request)
                        .retrieve()
                        .bodyToFlux(OllamaChatStreamResponse.class)
                        .timeout(requestTimeout);
        return resilience
                .flux(ResilienceNames.LLM, call)
                .filter(
                        response ->
                                response.message() != null && response.message().content() != null)
                .map(response -> response.message().content())
                .filter(token -> !token.isEmpty())
                .onErrorMap(
                        exception -> !(exception instanceof ApplicationException),
                        exception -> new QueryException(ErrorCode.LLM_STREAM_FAILED, exception));
    }

    private record OllamaChatRequest(
            String model, List<OllamaMessage> messages, boolean stream, OllamaOptions options) {}

    private record OllamaOptions(double temperature) {}

    private record OllamaMessage(String role, String content) {}

    private record OllamaChatStreamResponse(OllamaMessage message, boolean done) {}
}
