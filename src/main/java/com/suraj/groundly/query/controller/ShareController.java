package com.suraj.groundly.query.controller;

import com.suraj.groundly.query.common.ApiPaths;
import com.suraj.groundly.query.dto.ShareLinkResponse;
import com.suraj.groundly.query.dto.ShareRequest;
import com.suraj.groundly.query.share.ShareService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** The signed-in person's share links: make, update, list and remove them. */
@RestController
public class ShareController {

    private final ShareService shares;

    public ShareController(ShareService shares) {
        this.shares = shares;
    }

    /** Shares the chat as it is now, or updates its link to include the newest messages. */
    @PostMapping(ApiPaths.CONVERSATIONS + ApiPaths.CONVERSATION_SHARE)
    public Mono<ShareLinkResponse> share(
            @PathVariable UUID id, @Valid @RequestBody ShareRequest request) {
        return shares.share(id, request.audience());
    }

    @GetMapping(ApiPaths.CONVERSATIONS + ApiPaths.CONVERSATION_SHARE)
    public Mono<ShareLinkResponse> forConversation(@PathVariable UUID id) {
        return shares.forConversation(id);
    }

    @GetMapping(ApiPaths.SHARES)
    public Mono<List<ShareLinkResponse>> list() {
        return shares.list();
    }

    /** Changes who can open a link, without taking a new copy of the chat. */
    @PatchMapping(ApiPaths.SHARES + ApiPaths.SHARE_BY_TOKEN)
    public Mono<ShareLinkResponse> changeAudience(
            @PathVariable String token, @Valid @RequestBody ShareRequest request) {
        return shares.changeAudience(token, request.audience());
    }

    /** Turns the link off. Anyone who opens it afterwards sees that it was removed. */
    @DeleteMapping(ApiPaths.SHARES + ApiPaths.SHARE_BY_TOKEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Mono<Void> revoke(@PathVariable String token) {
        return shares.revoke(token);
    }
}
