package com.suraj.groundly.query.dto;

import java.time.Instant;

/**
 * How many questions a person asked today. A limit of 0 means there is none.
 *
 * @param questionsToday questions asked today
 * @param questionLimit questions allowed each day
 * @param resetsAt when today's count starts again
 */
public record QuestionUsageResponse(int questionsToday, int questionLimit, Instant resetsAt) {}
