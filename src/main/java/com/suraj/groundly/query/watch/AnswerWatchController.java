package com.suraj.groundly.query.watch;

import com.suraj.groundly.query.common.ApiPaths;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** Questions the person watches, so they hear when a new upload changes the answer. */
@RestController
@RequestMapping(ApiPaths.WATCHES)
public class AnswerWatchController {

    private final AnswerWatchService service;

    public AnswerWatchController(AnswerWatchService service) {
        this.service = service;
    }

    @GetMapping
    public Mono<List<WatchView>> list() {
        return service.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<WatchView> watch(@Valid @RequestBody WatchRequest request) {
        return service.watch(request);
    }

    @DeleteMapping(ApiPaths.WATCH_BY_ID)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Mono<Void> stop(@PathVariable UUID id) {
        return service.stop(id);
    }

    @PostMapping(ApiPaths.WATCH_SEEN)
    public Mono<WatchView> seen(@PathVariable UUID id) {
        return service.markSeen(id);
    }

    @PostMapping(ApiPaths.WATCHES_CHECK)
    public Mono<WatchCheckResponse> check(@RequestParam(defaultValue = "false") boolean force) {
        return service.check(force);
    }
}
