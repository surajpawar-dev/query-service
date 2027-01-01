package com.suraj.groundly.query.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * How well the documents back an answer, worked out by matching each sentence of the answer against
 * the passages it was given.
 *
 * @param score 0 to 100; missing when the answer could not be checked
 * @param level the score in words
 * @param supportedSentences sentences whose words are found in the passages
 * @param checkedSentences sentences that were checked; very short ones are left out
 * @param unsupported up to a few sentences that the passages do not back
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Grounding(
        Integer score,
        GroundingLevel level,
        int supportedSentences,
        int checkedSentences,
        List<String> unsupported) {

    /** Nothing in the documents matched the question. */
    public static Grounding notFound() {
        return new Grounding(0, GroundingLevel.NOT_FOUND, 0, 0, List.of());
    }

    public static Grounding notChecked() {
        return new Grounding(null, GroundingLevel.NOT_CHECKED, 0, 0, List.of());
    }
}
