package com.suraj.groundly.query.feedback;

import com.suraj.groundly.query.conversation.ConversationNotFoundException;
import com.suraj.groundly.query.conversation.ConversationStore;
import com.suraj.groundly.query.dto.AnswerFeedbackResponse;
import com.suraj.groundly.query.dto.FeedbackRating;
import com.suraj.groundly.query.dto.FeedbackRequest;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.AnswerFeedback;
import com.suraj.groundly.query.entity.ConversationMessage;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import com.suraj.groundly.query.repository.AnswerFeedbackRepository;
import com.suraj.groundly.query.repository.ConversationMessageRepository;
import com.suraj.groundly.query.repository.ConversationRepository;
import com.suraj.groundly.query.savedanswer.SavedAnswerStore;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ratings on answers in the database. Only the chat's owner can rate its answers, and a chat
 * someone else owns is reported as not found. These calls block, so {@link AnswerFeedbackService}
 * runs them off the event loop.
 */
@Service
@RequiredArgsConstructor
public class AnswerFeedbackStore {

    private final ConversationRepository conversations;
    private final ConversationMessageRepository messages;
    private final AnswerFeedbackRepository feedback;
    private final SavedAnswerStore savedAnswers;
    private final Clock clock;

    /**
     * Saves or replaces the rating on one answer. A thumbs down also drops the saved copies of the
     * answer, so the question is answered afresh next time.
     */
    @Transactional
    public AnswerFeedbackResponse rate(
            String ownerId, UUID conversationId, UUID messageId, FeedbackRequest request) {
        ConversationMessage answer = ownedAnswer(ownerId, conversationId, messageId);
        Instant now = clock.instant();
        AnswerFeedback rating =
                feedback.findByMessageId(messageId)
                        .orElseGet(() -> newRating(ownerId, answer, now));
        rating.setRating(request.rating());
        rating.setComment(textOrNull(request.comment()));
        rating.setUpdatedAt(now);
        if (request.rating() == FeedbackRating.DOWN && !rating.getQuestion().isEmpty()) {
            savedAnswers.forget(ownerId, rating.getQuestion());
        }
        return response(feedback.save(rating));
    }

    /** Takes a rating back. Removing one that was never given does nothing. */
    @Transactional
    public void remove(String ownerId, UUID conversationId, UUID messageId) {
        ownedAnswer(ownerId, conversationId, messageId);
        feedback.findByMessageId(messageId).ifPresent(feedback::delete);
    }

    /** The owner's ratings, all of them or only ups or downs. */
    @Transactional(readOnly = true)
    public Page<AnswerFeedbackResponse> list(
            String ownerId, FeedbackRating rating, Pageable pageable) {
        Page<AnswerFeedback> page =
                rating == null
                        ? feedback.findByOwnerId(ownerId, pageable)
                        : feedback.findByOwnerIdAndRating(ownerId, rating, pageable);
        return page.map(AnswerFeedbackStore::response);
    }

    private ConversationMessage ownedAnswer(String ownerId, UUID conversationId, UUID messageId) {
        if (!conversations.existsByIdAndOwnerId(conversationId, ownerId)) {
            throw new ConversationNotFoundException(conversationId);
        }
        ConversationMessage message =
                messages.findByIdAndConversationId(messageId, conversationId)
                        .orElseThrow(
                                () ->
                                        new QueryException(
                                                ErrorCode.ANSWER_NOT_FOUND,
                                                "Answer not found: " + messageId));
        if (!ConversationStore.ASSISTANT.equals(message.getRole())) {
            throw new QueryException(ErrorCode.NOT_AN_ANSWER);
        }
        return message;
    }

    private AnswerFeedback newRating(String ownerId, ConversationMessage answer, Instant now) {
        AnswerFeedback rating = new AnswerFeedback();
        rating.setId(UUID.randomUUID());
        rating.setMessageId(answer.getId());
        rating.setConversationId(answer.getConversationId());
        rating.setOwnerId(ownerId);
        rating.setQuestion(questionBefore(answer));
        rating.setAnswer(answer.getContent());
        rating.setSources(answer.getSources());
        rating.setTopScore(topScore(answer.getSources()));
        rating.setCreatedAt(now);
        return rating;
    }

    private String questionBefore(ConversationMessage answer) {
        return messages.findByConversationIdAndPosition(
                        answer.getConversationId(), answer.getPosition() - 1)
                .filter(m -> ConversationStore.USER.equals(m.getRole()))
                .map(ConversationMessage::getContent)
                .orElse("");
    }

    static Double topScore(List<SourceChunk> sources) {
        if (sources == null || sources.isEmpty()) {
            return null;
        }
        return sources.stream().mapToDouble(SourceChunk::score).max().orElseThrow();
    }

    private static String textOrNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private static AnswerFeedbackResponse response(AnswerFeedback rating) {
        return new AnswerFeedbackResponse(
                rating.getMessageId(),
                rating.getConversationId(),
                rating.getRating(),
                rating.getComment(),
                rating.getQuestion(),
                rating.getAnswer(),
                rating.getSources() == null ? List.of() : rating.getSources(),
                rating.getTopScore(),
                rating.getCreatedAt(),
                rating.getUpdatedAt());
    }
}
