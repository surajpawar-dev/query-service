package com.suraj.groundly.query.controller;

import com.suraj.groundly.query.common.ApiPaths;
import com.suraj.groundly.query.dto.QuestionUsageResponse;
import com.suraj.groundly.query.usage.QuestionLimitService;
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
