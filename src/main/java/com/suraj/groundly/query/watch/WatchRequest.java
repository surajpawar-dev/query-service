package com.suraj.groundly.query.watch;

import com.suraj.groundly.query.dto.QueryMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * A question to watch.
 *
 * @param mode which documents to answer from; all of them when left out. A general question with no
 *     documents can't be watched, since no upload changes it
 * @param documentIds the documents, for a question about some of them
 */
public record WatchRequest(
        @NotBlank @Size(max = 2000) String question,
        QueryMode mode,
        @Size(max = 50) List<UUID> documentIds) {

    /** The mode used, all documents when none or the general mode was given. */
    public QueryMode modeOrDefault() {
        return mode == null || mode == QueryMode.GENERAL ? QueryMode.ALL_DOCUMENTS : mode;
    }
}
