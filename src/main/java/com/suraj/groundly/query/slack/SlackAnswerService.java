package com.suraj.groundly.query.slack;

import com.suraj.groundly.query.config.QueryProperties;
import com.suraj.groundly.query.config.SlackProperties;
import com.suraj.groundly.query.conversation.ConversationalQueryService;
import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.QueryMode;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import com.suraj.groundly.query.usage.QuestionLimitService;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Answers a question from Slack the same way the chat does, across all of the account's documents,
 * and collects the streamed answer into one message. The question counts toward the account's daily
 * limit and is not saved as a chat.
 */
@Service
@ConditionalOnProperty(prefix = "app.slack", name = "enabled", havingValue = "true")
public class SlackAnswerService {

    private final ConversationalQueryService queryService;
    private final QuestionLimitService questionLimits;
    private final GroundlyAccount account;
    private final SlackProperties slack;
    private final int maxQuestionLength;

    public SlackAnswerService(
            ConversationalQueryService queryService,
            QuestionLimitService questionLimits,
            GroundlyAccount account,
            SlackProperties slack,
            QueryProperties query) {
        this.queryService = queryService;
        this.questionLimits = questionLimits;
        this.account = account;
        this.slack = slack;
        this.maxQuestionLength = query.maxQuestionLength();
    }

    public Mono<SlackAnswer> answer(String question) {
        if (question.length() > maxQuestionLength) {
            return Mono.error(new QueryException(ErrorCode.QUESTION_TOO_LONG));
        }
        QueryRequest request =
                new QueryRequest(
                        question,
                        QueryMode.ALL_DOCUMENTS,
                        slack.topK(),
                        List.of(),
                        true,
                        List.of());
        Mono<SlackAnswer> answer =
                questionLimits
                        .countQuestion()
                        .thenMany(Flux.defer(() -> queryService.stream(request)))
                        .collect(Collected::new, Collected::add)
                        .map(Collected::toAnswer);
        return account.authentication()
                .flatMap(asked -> asAccount(answer, asked))
                .timeout(slack.answerTimeout())
                // A refused or stale token is swapped for a new one on the next question.
                .doOnError(failure -> account.forget());
    }

    private static Mono<SlackAnswer> asAccount(
            Mono<SlackAnswer> answer, Optional<Authentication> authentication) {
        return authentication
                .map(
                        who ->
                                answer.contextWrite(
                                        ReactiveSecurityContextHolder.withAuthentication(who)))
                .orElse(answer);
    }

    /** The streamed events of one answer, gathered as they arrive. */
    private static final class Collected {

        private final StringBuilder text = new StringBuilder();
        private List<SourceChunk> sources = List.of();
        private Grounding grounding;

        Collected add(QueryStreamEvent event) {
            switch (event.type()) {
                case QueryStreamEvent.TYPE_TOKEN -> {
                    if (event.content() != null) {
                        text.append(event.content());
                    }
                }
                case QueryStreamEvent.TYPE_SOURCES -> {
                    if (event.sources() != null) {
                        sources = event.sources();
                    }
                }
                case QueryStreamEvent.TYPE_DONE -> grounding = event.grounding();
                default -> {
                    // Other event types carry nothing a Slack message shows.
                }
            }
            return this;
        }

        SlackAnswer toAnswer() {
            return new SlackAnswer(text.toString().strip(), sources, grounding);
        }
    }
}
