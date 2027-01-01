package com.suraj.groundly.query.controller;

import com.suraj.groundly.query.common.ApiPaths;
import com.suraj.groundly.query.dto.ConversationSummary;
import com.suraj.groundly.query.dto.SharedChatView;
import com.suraj.groundly.query.share.ShareService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/**
 * Opening a share link. Reading is open to anyone when the link allows it; continuing the chat
 * needs a sign-in.
 */
@RestController
@RequestMapping(ApiPaths.SHARED)
public class SharedChatController {

    private final ShareService shares;

    public SharedChatController(ShareService shares) {
        this.shares = shares;
    }

    @GetMapping(ApiPaths.SHARE_BY_TOKEN)
    public Mono<ResponseEntity<SharedChatView>> view(@PathVariable String token) {
        return shares.view(token)
                .map(
                        view ->
                                ResponseEntity.ok()
                                        .cacheControl(CacheControl.noStore())
                                        .header("X-Robots-Tag", "noindex")
                                        .body(view));
    }

    @PostMapping(ApiPaths.SHARED_CONTINUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<ConversationSummary> continueChat(@PathVariable String token) {
        return shares.continueChat(token);
    }
}
