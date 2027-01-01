package com.suraj.groundly.query.savedanswer;

import com.suraj.groundly.query.config.SavedAnswerProperties;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.SavedAnswer;
import com.suraj.groundly.query.repository.SavedAnswerRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saved answers in the database, each kept for one person. These calls block, so {@link
 * SavedAnswerService} runs them off the event loop.
 */
@Service
@RequiredArgsConstructor
public class SavedAnswerStore {

    private final SavedAnswerRepository answers;
    private final SavedAnswerProperties properties;
    private final Clock clock;

    /** The saved answer for this key, if one is still fresh. */
    @Transactional(readOnly = true)
    public Optional<SavedAnswer> find(String ownerId, SavedAnswerKey key) {
        Instant now = clock.instant();
        return answers.findByOwnerIdAndCacheKey(ownerId, key.cacheKey())
                .filter(answer -> answer.getExpiresAt().isAfter(now));
    }

    /**
     * Keeps an answer in place of any earlier one for the same key, and clears the person's answers
     * that are past their time.
     */
    @Transactional
    public void save(
            String ownerId,
            SavedAnswerKey key,
            String question,
            String answer,
            List<SourceChunk> sources) {
        Instant now = clock.instant();
        answers.deleteExpired(ownerId, now);
        SavedAnswer saved =
                answers.findByOwnerIdAndCacheKey(ownerId, key.cacheKey())
                        .orElseGet(() -> newAnswer(ownerId, key));
        saved.setQuestion(question);
        saved.setAnswer(answer);
        saved.setSources(sources.isEmpty() ? null : List.copyOf(sources));
        saved.setCreatedAt(now);
        saved.setExpiresAt(now.plus(properties.timeToLive()));
        answers.save(saved);
    }

    /** Drops every saved answer the person has for this question, whatever was searched. */
    @Transactional
    public void forget(String ownerId, String question) {
        answers.deleteByQuestion(ownerId, SavedAnswerKey.questionHash(question));
    }

    private static SavedAnswer newAnswer(String ownerId, SavedAnswerKey key) {
        SavedAnswer answer = new SavedAnswer();
        answer.setId(UUID.randomUUID());
        answer.setOwnerId(ownerId);
        answer.setCacheKey(key.cacheKey());
        answer.setQuestionHash(key.questionHash());
        return answer;
    }
}
