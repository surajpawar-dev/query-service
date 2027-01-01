package com.suraj.groundly.query.claims;

/** What the documents say about one sentence of the checked text. */
public enum ClaimVerdict {
    /** A passage says the same thing. */
    SUPPORTED,
    /** A passage on the same point gives a different number, or says the opposite. */
    CONTRADICTED,
    /** No passage says this. */
    NOT_FOUND,
    /** Too short to check, such as a greeting or a heading. */
    NOT_CHECKED
}
