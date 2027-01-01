package com.suraj.groundly.query.watch;

import com.suraj.groundly.query.config.AnswerWatchProperties;
import com.suraj.groundly.query.entity.AnswerWatch;
import com.suraj.groundly.query.repository.AnswerWatchRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the person's watched questions. Every call is limited to the person's own. */
@Component
public class AnswerWatchStore {

    /** Changes not yet seen first, then the latest change, then the newest question. */
    static final Comparator<AnswerWatch> ORDER =
            Comparator.comparing(AnswerWatch::isSeen)
                    .thenComparing(
                            AnswerWatch::getChangedAt,
                            Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(AnswerWatch::getCreatedAt, Comparator.reverseOrder());

    private final AnswerWatchRepository watches;
    private final AnswerWatchProperties properties;
    private final Clock clock;

    public AnswerWatchStore(
            AnswerWatchRepository watches, AnswerWatchProperties properties, Clock clock) {
        this.watches = watches;
        this.properties = properties;
        this.clock = clock;
    }

    /** Fails when the person already watches as many questions as allowed. */
    @Transactional(readOnly = true)
    public void ensureRoom(String ownerId) {
        if (watches.countByOwnerId(ownerId) >= properties.maxPerPerson()) {
            throw new WatchLimitException(properties.maxPerPerson());
        }
    }

    @Transactional
    public AnswerWatch create(String ownerId, WatchRequest request, WatchedAnswer answer) {
        ensureRoom(ownerId);
        Instant now = clock.instant();
        AnswerWatch watch = new AnswerWatch();
        watch.setId(UUID.randomUUID());
        watch.setOwnerId(ownerId);
        watch.setQuestion(request.question().strip());
        watch.setMode(request.modeOrDefault().name());
        watch.setDocumentIds(request.documentIds());
        watch.setAnswer(answer.answer());
        watch.setSources(answer.sources());
        watch.setGrounding(answer.grounding());
        watch.setFingerprint(AnswerFingerprint.ofSources(answer.sources()));
        watch.setSeen(true);
        watch.setCheckedAt(now);
        watch.setCreatedAt(now);
        return watches.save(watch);
    }

    @Transactional(readOnly = true)
    public List<AnswerWatch> list(String ownerId) {
        return watches.findByOwnerIdOrderByCreatedAtDesc(ownerId).stream().sorted(ORDER).toList();
    }

    /**
     * The watches a check should look at: all of them when forced, else those not looked at lately.
     */
    @Transactional(readOnly = true)
    public List<AnswerWatch> due(String ownerId, boolean force) {
        Instant before = clock.instant().minus(properties.recheckAfter());
        return watches.findByOwnerIdOrderByCreatedAtDesc(ownerId).stream()
                .filter(watch -> force || !watch.getCheckedAt().isAfter(before))
                .toList();
    }

    @Transactional
    public void delete(String ownerId, UUID id) {
        watches.delete(owned(ownerId, id));
    }

    @Transactional
    public AnswerWatch markSeen(String ownerId, UUID id) {
        AnswerWatch watch = owned(ownerId, id);
        watch.setSeen(true);
        return watch;
    }

    /** The passages are the same as last time, so the answer stands. */
    @Transactional
    public void markChecked(UUID id) {
        watches.findById(id).ifPresent(watch -> watch.setCheckedAt(clock.instant()));
    }

    /**
     * Keeps a new answer. When its words differ from the last one, the last one is kept beside it
     * and the change waits to be seen; when they don't, only what it came from is updated.
     *
     * @return true when the answer changed
     */
    @Transactional
    public boolean record(UUID id, WatchedAnswer answer) {
        AnswerWatch watch = watches.findById(id).orElse(null);
        if (watch == null) {
            return false;
        }
        Instant now = clock.instant();
        boolean changed = !AnswerFingerprint.sameAnswer(watch.getAnswer(), answer.answer());
        if (changed) {
            watch.setPreviousAnswer(watch.getAnswer());
            watch.setPreviousSources(watch.getSources());
            watch.setPreviousGrounding(watch.getGrounding());
            watch.setChangedAt(now);
            watch.setSeen(false);
        }
        watch.setAnswer(answer.answer());
        watch.setSources(answer.sources());
        watch.setGrounding(answer.grounding());
        watch.setFingerprint(AnswerFingerprint.ofSources(answer.sources()));
        watch.setCheckedAt(now);
        return changed;
    }

    private AnswerWatch owned(String ownerId, UUID id) {
        return watches.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new WatchNotFoundException(id));
    }
}
