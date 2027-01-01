package com.suraj.groundly.query.dto;

/** How strongly the documents back an answer. */
public enum GroundingLevel {
    /** Nearly every sentence is found in the passages. */
    STRONG,
    /** Some sentences go beyond the passages. */
    PARTIAL,
    /** Most of the answer is not in the passages. */
    WEAK,
    /** Nothing in the documents matched the question, so no answer was made up. */
    NOT_FOUND,
    /** The answer could not be compared, for example because it is in another language. */
    NOT_CHECKED
}
