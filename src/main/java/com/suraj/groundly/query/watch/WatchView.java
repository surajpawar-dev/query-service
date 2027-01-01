package com.suraj.groundly.query.watch;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.AnswerWatch;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A watched question as the person sees it.
 *
 * @param changed true when the answer changed and the person has not looked at it yet
 * @param previousAnswer the answer before the latest change, with its sources and grounding
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WatchView(
        UUID id,
        String question,
        String mode,
        List<UUID> documentIds,
        String answer,
        List<SourceChunk> sources,
        Grounding grounding,
        boolean changed,
        String previousAnswer,
        List<SourceChunk> previousSources,
        Grounding previousGrounding,
        Instant changedAt,
        Instant checkedAt,
        Instant createdAt) {

    static WatchView of(AnswerWatch watch) {
        return new WatchView(
                watch.getId(),
                watch.getQuestion(),
                watch.getMode(),
                watch.getDocumentIds(),
                watch.getAnswer(),
                watch.getSources(),
                watch.getGrounding(),
                !watch.isSeen(),
                watch.getPreviousAnswer(),
                watch.getPreviousSources(),
                watch.getPreviousGrounding(),
                watch.getChangedAt(),
                watch.getCheckedAt(),
                watch.getCreatedAt());
    }
}
