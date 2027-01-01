package com.suraj.groundly.query.controller;

import com.suraj.groundly.query.common.ApiPaths;
import com.suraj.groundly.query.dto.AnswerFeedbackResponse;
import com.suraj.groundly.query.dto.FeedbackRating;
import com.suraj.groundly.query.dto.FeedbackRequest;
import com.suraj.groundly.query.dto.PageResponse;
import com.suraj.groundly.query.feedback.AnswerFeedbackService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** Thumbs up or down on answers in the signed-in person's chats. */
@RestController
@Validated
public class FeedbackController {

    static final int MAX_PAGE_SIZE = 100;
    private static final String UPDATED_AT = "updatedAt";

    private final AnswerFeedbackService feedback;

    public FeedbackController(AnswerFeedbackService feedback) {
        this.feedback = feedback;
    }

    @PutMapping(ApiPaths.CONVERSATIONS + ApiPaths.ANSWER_FEEDBACK)
    public Mono<AnswerFeedbackResponse> rate(
            @PathVariable UUID id,
            @PathVariable UUID messageId,
            @Valid @RequestBody FeedbackRequest request) {
        return feedback.rate(id, messageId, request);
    }

    @DeleteMapping(ApiPaths.CONVERSATIONS + ApiPaths.ANSWER_FEEDBACK)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Mono<Void> remove(@PathVariable UUID id, @PathVariable UUID messageId) {
        return feedback.remove(id, messageId);
    }

    @GetMapping(ApiPaths.FEEDBACK)
    public Mono<PageResponse<AnswerFeedbackResponse>> list(
            @RequestParam(required = false) FeedbackRating rating,
            @RequestParam(defaultValue = "0") @PositiveOrZero int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size) {
        return feedback.list(
                rating, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, UPDATED_AT)));
    }
}
