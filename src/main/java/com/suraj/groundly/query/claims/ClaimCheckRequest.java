package com.suraj.groundly.query.claims;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Text to check against the documents.
 *
 * @param text a paragraph, report or email
 * @param documentIds checks against these documents only; every document when empty
 */
public record ClaimCheckRequest(
        @NotBlank @Size(max = ClaimCheckRequest.MAX_LENGTH) String text, List<UUID> documentIds) {

    /** The longest text one check takes. */
    public static final int MAX_LENGTH = 6000;

    public ClaimCheckRequest {
        documentIds = documentIds == null ? List.of() : List.copyOf(documentIds);
    }
}
