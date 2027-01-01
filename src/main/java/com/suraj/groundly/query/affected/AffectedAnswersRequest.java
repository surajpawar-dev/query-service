package com.suraj.groundly.query.affected;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * A document that was replaced by a new version, and the sentences of it that changed.
 *
 * @param documentId the earlier version
 * @param changedSentences sentences of the earlier version that were changed or removed; when
 *     empty, every answer that used the document counts as affected
 */
public record AffectedAnswersRequest(
        @NotNull UUID documentId,
        @Size(max = AffectedAnswersRequest.MAX_SENTENCES) List<@Size(max = 2000) String> changedSentences) {

    public static final int MAX_SENTENCES = 300;

    public AffectedAnswersRequest {
        changedSentences = changedSentences == null ? List.of() : List.copyOf(changedSentences);
    }
}
