package com.suraj.groundly.query.affected;

import com.suraj.groundly.query.common.ApiPaths;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** Answers built from a document that has since changed. */
@RestController
@RequestMapping(ApiPaths.ANSWERS)
public class AffectedAnswerController {

    static final String FORGOTTEN = "forgotten";

    private final AffectedAnswerService service;

    public AffectedAnswerController(AffectedAnswerService service) {
        this.service = service;
    }

    @PostMapping(ApiPaths.ANSWERS_AFFECTED)
    public Mono<AffectedAnswersResponse> affected(
            @Valid @RequestBody AffectedAnswersRequest request) {
        return service.find(request);
    }

    /**
     * Forgets the saved answers built from the document, so the same question is answered afresh.
     */
    @DeleteMapping(ApiPaths.ANSWERS_SAVED)
    public Mono<Map<String, Integer>> forgetSaved(@RequestParam UUID documentId) {
        return service.forgetSaved(documentId).map(count -> Map.of(FORGOTTEN, count));
    }
}
