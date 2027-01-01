package com.suraj.groundly.query.conversation;

import com.suraj.groundly.query.config.ConversationProperties;
import com.suraj.groundly.query.dto.ChatScope;
import com.suraj.groundly.query.dto.ConversationDetail;
import com.suraj.groundly.query.dto.ConversationMessageResponse;
import com.suraj.groundly.query.dto.ConversationSummary;
import com.suraj.groundly.query.dto.FeedbackRating;
import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.QueryHistoryMessage;
import com.suraj.groundly.query.dto.SharedMessage;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.AnswerFeedback;
import com.suraj.groundly.query.entity.Conversation;
import com.suraj.groundly.query.entity.ConversationMessage;
import com.suraj.groundly.query.repository.AnswerFeedbackRepository;
import com.suraj.groundly.query.repository.ConversationMessageRepository;
import com.suraj.groundly.query.repository.ConversationRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saved chats in the database. Every call names the owner, and a chat someone else owns is reported
 * as not found. These calls block, so {@link ConversationService} runs them off the event loop.
 */
@Service
@RequiredArgsConstructor
public class ConversationStore {

    static final String NEW_CHAT_TITLE = "New chat";
    public static final String USER = "user";
    public static final String ASSISTANT = "assistant";
    static final int AUTO_TITLE_LENGTH = 60;

    /** Longest earlier message sent with a question, matching what a caller may send. */
    static final int HISTORY_MESSAGE_LIMIT = 4000;

    private static final String ELLIPSIS = "...";

    private final ConversationRepository conversations;
    private final ConversationMessageRepository messages;
    private final AnswerFeedbackRepository feedback;
    private final ConversationProperties properties;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Page<ConversationSummary> list(String ownerId, Pageable pageable) {
        return conversations.findByOwnerId(ownerId, pageable).map(ConversationStore::summary);
    }

    @Transactional
    public ConversationSummary create(String ownerId, String title) {
        Instant now = clock.instant();
        Conversation conversation = new Conversation();
        conversation.setId(UUID.randomUUID());
        conversation.setOwnerId(ownerId);
        conversation.setTitle(title == null || title.isBlank() ? NEW_CHAT_TITLE : title.strip());
        conversation.setCreatedAt(now);
        conversation.setUpdatedAt(now);
        return summary(conversations.save(conversation));
    }

    /**
     * Starts a chat for the owner holding copies of the given messages, in order, so they can carry
     * on a chat someone shared with them.
     */
    @Transactional
    public ConversationSummary copy(String ownerId, String title, List<SharedMessage> copied) {
        ConversationSummary created = create(ownerId, title);
        Conversation conversation = owned(ownerId, created.id());
        for (SharedMessage message : copied) {
            append(
                    conversation,
                    message.role(),
                    message.content(),
                    message.sources(),
                    message.grounding());
        }
        return summary(conversation);
    }

    @Transactional(readOnly = true)
    public ConversationDetail get(String ownerId, UUID conversationId) {
        Conversation conversation = owned(ownerId, conversationId);
        List<ConversationMessage> saved =
                messages.findByConversationIdOrderByPositionAsc(conversationId);
        Map<UUID, FeedbackRating> ratings = ratings(saved);
        List<ConversationMessageResponse> all =
                saved.stream().map(m -> response(m, ratings.get(m.getId()))).toList();
        return new ConversationDetail(
                conversation.getId(),
                conversation.getTitle(),
                conversation.getCreatedAt(),
                conversation.getUpdatedAt(),
                all,
                scope(conversation));
    }

    @Transactional
    public ConversationSummary rename(String ownerId, UUID conversationId, String title) {
        Conversation conversation = owned(ownerId, conversationId);
        conversation.setTitle(title.strip());
        conversation.setUpdatedAt(clock.instant());
        return summary(conversation);
    }

    @Transactional
    public void delete(String ownerId, UUID conversationId) {
        conversations.delete(owned(ownerId, conversationId));
    }

    /**
     * Saves a question to a chat and returns the messages before it, oldest first, to send with it.
     * A chat still called {@value #NEW_CHAT_TITLE} is named after its first question, and the chat
     * keeps the scope the question was asked in, so it reopens there.
     */
    @Transactional
    public List<QueryHistoryMessage> recordQuestion(
            String ownerId, UUID conversationId, String question, ChatScope scope) {
        Conversation conversation =
                conversations
                        .lockOwned(conversationId, ownerId)
                        .orElseThrow(() -> new ConversationNotFoundException(conversationId));
        List<QueryHistoryMessage> history = recentHistory(conversationId);
        append(conversation, USER, question, null, null);
        if (scope != null) {
            conversation.setScopeMode(scope.mode());
            conversation.setScopeDocumentIds(
                    scope.documentIds().isEmpty() ? null : scope.documentIds());
            conversation.setScopeCollectionId(scope.collectionId());
        }
        if (NEW_CHAT_TITLE.equals(conversation.getTitle())) {
            conversation.setTitle(autoTitle(question));
        }
        return history;
    }

    /**
     * Saves an answer, its sources and how well they back it after the question, and returns the
     * answer's id.
     */
    @Transactional
    public UUID recordAnswer(
            String ownerId,
            UUID conversationId,
            String answer,
            List<SourceChunk> sources,
            Grounding grounding) {
        Conversation conversation =
                conversations
                        .lockOwned(conversationId, ownerId)
                        .orElseThrow(() -> new ConversationNotFoundException(conversationId));
        return append(conversation, ASSISTANT, answer, sources, grounding);
    }

    private static ChatScope scope(Conversation conversation) {
        if (conversation.getScopeMode() == null) {
            return null;
        }
        return new ChatScope(
                conversation.getScopeMode(),
                conversation.getScopeDocumentIds(),
                conversation.getScopeCollectionId());
    }

    private UUID append(
            Conversation conversation,
            String role,
            String content,
            List<SourceChunk> sources,
            Grounding grounding) {
        Instant now = clock.instant();
        ConversationMessage message = new ConversationMessage();
        message.setId(UUID.randomUUID());
        message.setConversationId(conversation.getId());
        message.setPosition(messages.lastPosition(conversation.getId()) + 1);
        message.setRole(role);
        message.setContent(content);
        message.setSources(sources == null || sources.isEmpty() ? null : List.copyOf(sources));
        message.setGrounding(grounding);
        message.setCreatedAt(now);
        messages.save(message);
        conversation.setUpdatedAt(now);
        return message.getId();
    }

    private List<QueryHistoryMessage> recentHistory(UUID conversationId) {
        int size = properties.historySize();
        if (size == 0) {
            return List.of();
        }
        List<QueryHistoryMessage> newestFirst =
                new ArrayList<>(
                        messages
                                .findByConversationIdOrderByPositionDesc(
                                        conversationId, PageRequest.of(0, size))
                                .stream()
                                .map(
                                        m ->
                                                new QueryHistoryMessage(
                                                        m.getRole(), clip(m.getContent())))
                                .toList());
        Collections.reverse(newestFirst);
        return newestFirst;
    }

    private Conversation owned(String ownerId, UUID conversationId) {
        return conversations
                .findByIdAndOwnerId(conversationId, ownerId)
                .orElseThrow(() -> new ConversationNotFoundException(conversationId));
    }

    private static String clip(String content) {
        return content.length() <= HISTORY_MESSAGE_LIMIT
                ? content
                : content.substring(0, HISTORY_MESSAGE_LIMIT);
    }

    static String autoTitle(String question) {
        String flat = question.strip().replaceAll("\\s+", " ");
        return flat.length() <= AUTO_TITLE_LENGTH
                ? flat
                : flat.substring(0, AUTO_TITLE_LENGTH - ELLIPSIS.length()).strip() + ELLIPSIS;
    }

    private static ConversationSummary summary(Conversation conversation) {
        return new ConversationSummary(
                conversation.getId(),
                conversation.getTitle(),
                conversation.getCreatedAt(),
                conversation.getUpdatedAt());
    }

    private Map<UUID, FeedbackRating> ratings(List<ConversationMessage> saved) {
        List<UUID> answers =
                saved.stream()
                        .filter(m -> ASSISTANT.equals(m.getRole()))
                        .map(ConversationMessage::getId)
                        .toList();
        if (answers.isEmpty()) {
            return Map.of();
        }
        return feedback.findByMessageIdIn(answers).stream()
                .collect(Collectors.toMap(AnswerFeedback::getMessageId, AnswerFeedback::getRating));
    }

    private static ConversationMessageResponse response(
            ConversationMessage message, FeedbackRating feedback) {
        return new ConversationMessageResponse(
                message.getId(),
                message.getRole(),
                message.getContent(),
                message.getSources() == null ? List.of() : message.getSources(),
                message.getCreatedAt(),
                feedback,
                message.getGrounding());
    }
}
