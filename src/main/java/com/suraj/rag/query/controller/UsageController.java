package com.suraj.rag.query.controller;

import com.suraj.rag.query.common.ApiPaths;
import com.suraj.rag.query.dto.QuestionUsageResponse;
import com.suraj.rag.query.usage.QuestionLimitService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** How many questions the caller asked today and how many they may ask. */
@RestController
public class UsageController {

    private final QuestionLimitService limits;

    public UsageController(QuestionLimitService limits) {
        this.limits = limits;
    }

    @GetMapping(ApiPaths.USAGE)
    public Mono<QuestionUsageResponse> usage() {
        return limits.usage();
    }
}
