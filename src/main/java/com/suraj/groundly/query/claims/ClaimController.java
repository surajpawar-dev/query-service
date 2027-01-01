package com.suraj.groundly.query.claims;

import com.suraj.groundly.query.common.ApiPaths;
import com.suraj.groundly.query.usage.QuestionLimitService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** Checks pasted text against the documents, sentence by sentence. */
@RestController
@RequestMapping(ApiPaths.CLAIMS)
public class ClaimController {

    private final ClaimCheckService claimCheckService;
    private final QuestionLimitService questionLimits;

    public ClaimController(
            ClaimCheckService claimCheckService, QuestionLimitService questionLimits) {
        this.claimCheckService = claimCheckService;
        this.questionLimits = questionLimits;
    }

    /** One check counts as one question toward the daily limit. */
    @PostMapping(ApiPaths.CLAIMS_CHECK)
    public Mono<ClaimCheckResponse> check(@Valid @RequestBody ClaimCheckRequest request) {
        return questionLimits
                .countQuestion()
                .then(Mono.defer(() -> claimCheckService.check(request)));
    }
}
