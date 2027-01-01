package com.suraj.groundly.query.controller;

import com.suraj.groundly.query.common.ApiPaths;
import com.suraj.groundly.query.conversation.ConversationService;
import com.suraj.groundly.query.dto.ConversationDetail;
import com.suraj.groundly.query.dto.ConversationSearchHit;
import com.suraj.groundly.query.dto.ConversationSummary;
import com.suraj.groundly.query.dto.ConversationTitleRequest;
import com.suraj.groundly.query.dto.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** The signed-in person's saved chats, newest activity first. */
@RestController
@Validated
@RequestMapping(ApiPaths.CONVERSATIONS)
public class ConversationController {

    static final int MAX_PAGE_SIZE = 100;
    static final int MAX_SEARCH_RESULTS = 50;
    static final int MAX_SEARCH_LENGTH = 200;
    private static final String UPDATED_AT = "updatedAt";

    private final ConversationService conversations;

    public ConversationController(ConversationService conversations) {
        this.conversations = conversations;
    }

    @GetMapping
    public Mono<PageResponse<ConversationSummary>> list(
            @RequestParam(defaultValue = "0") @PositiveOrZero int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size) {
        return conversations.list(
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, UPDATED_AT)));
    }

    /** Chats whose title or messages contain the words, newest activity first. */
    @GetMapping(ApiPaths.CONVERSATION_SEARCH)
    public Mono<List<ConversationSearchHit>> search(
            @RequestParam @NotBlank @Size(max = MAX_SEARCH_LENGTH) String q,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_SEARCH_RESULTS) int limit) {
        return conversations.search(q, limit);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<ConversationSummary> create(
            @Valid @RequestBody(required = false) ConversationTitleRequest request) {
        return conversations.create(request == null ? null : request.title());
    }

    @GetMapping(ApiPaths.CONVERSATION_BY_ID)
    public Mono<ConversationDetail> get(@PathVariable UUID id) {
        return conversations.get(id);
    }

    @PatchMapping(ApiPaths.CONVERSATION_BY_ID)
    public Mono<ConversationSummary> rename(
            @PathVariable UUID id, @Valid @RequestBody RenameRequest request) {
        return conversations.rename(id, request.title());
    }

    @DeleteMapping(ApiPaths.CONVERSATION_BY_ID)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Mono<Void> delete(@PathVariable UUID id) {
        return conversations.delete(id);
    }

    /** A chat's new title. */
    public record RenameRequest(
            @NotBlank @Size(max = ConversationTitleRequest.MAX_TITLE) String title) {}
}
