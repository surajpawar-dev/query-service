package com.suraj.groundly.query.claims;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The verdict on one sentence.
 *
 * @param index where the sentence stands in the text, from 0
 * @param reason one plain line on why, such as "The document says 3, not 5."
 * @param source the passage the verdict rests on; none when nothing was found
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ClaimResult(
        int index, String text, ClaimVerdict verdict, String reason, ClaimSource source) {}
