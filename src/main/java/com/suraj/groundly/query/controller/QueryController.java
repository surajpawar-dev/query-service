package com.suraj.groundly.query.controller;

import com.suraj.groundly.query.common.ApiPaths;
import com.suraj.groundly.query.conversation.ConversationalQueryService;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.usage.QuestionLimitService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping(ApiPaths.QUERY_BASE)
public class QueryController {

    private final ConversationalQueryService queryService;
    private final QuestionLimitService questionLimits;

    public QueryController(
            ConversationalQueryService queryService, QuestionLimitService questionLimits) {
        this.queryService = queryService;
        this.questionLimits = questionLimits;
    }

    @PostMapping(value = ApiPaths.QUERY_STREAM, produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<QueryStreamEvent>> streamAnswer(
            @Valid @RequestBody QueryRequest request) {
        return questionLimits
                .countQuestion()
                .thenMany(Flux.defer(() -> queryService.stream(request)))
                .map(event -> ServerSentEvent.builder(event).event(event.type()).build());
    }
}
