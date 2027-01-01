package com.suraj.groundly.query.share;

import com.suraj.groundly.query.conversation.ConversationNotFoundException;
import com.suraj.groundly.query.conversation.ConversationStore;
import com.suraj.groundly.query.dto.ConversationSummary;
import com.suraj.groundly.query.dto.ShareAudience;
import com.suraj.groundly.query.dto.ShareLinkResponse;
import com.suraj.groundly.query.dto.SharedChatView;
import com.suraj.groundly.query.dto.SharedMessage;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.Conversation;
import com.suraj.groundly.query.entity.ConversationMessage;
import com.suraj.groundly.query.entity.SharedChat;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import com.suraj.groundly.query.repository.ConversationMessageRepository;
import com.suraj.groundly.query.repository.ConversationRepository;
import com.suraj.groundly.query.repository.SharedChatRepository;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Share links in the database. A link holds a copy of the chat taken when it was shared, so new
 * messages stay private until the owner updates the link. These calls block, so {@link
 * ShareService} runs them off the event loop.
 */
@Service
@RequiredArgsConstructor
public class SharedChatStore {

    /** Random bytes in a link's token: 192 bits, 32 characters in the link. */
    static final int TOKEN_BYTES = 24;

    /** Marks a source that came from a shared chat, so the UI shows only its passage. */
    public static final String SHARED_KEY = "shared";

    static final String SOURCE_KEY = "source";
    static final String PAGE_KEY = "pageNumber";
    static final String CITATION_KEY = "citation";

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder TOKEN_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final SharedChatRepository shares;
    private final ConversationRepository conversations;
    private final ConversationMessageRepository messages;
    private final ConversationStore conversationStore;
    private final Clock clock;

    /** Makes the chat's link, or updates it to show the chat as it is now. */
    @Transactional
    public ShareLinkResponse share(String ownerId, UUID conversationId, ShareAudience audience) {
        Conversation conversation =
                conversations
                        .findByIdAndOwnerId(conversationId, ownerId)
                        .orElseThrow(() -> new ConversationNotFoundException(conversationId));
        List<ConversationMessage> saved =
                messages.findByConversationIdOrderByPositionAsc(conversationId);
        if (saved.isEmpty()) {
            throw new QueryException(ErrorCode.NOTHING_TO_SHARE);
        }
        Instant now = clock.instant();
        SharedChat share =
                shares.findByConversationIdAndOwnerId(conversationId, ownerId)
                        .orElseGet(
                                () -> {
                                    SharedChat created = new SharedChat();
                                    created.setId(UUID.randomUUID());
                                    created.setToken(newToken());
                                    created.setOwnerId(ownerId);
                                    created.setConversationId(conversationId);
                                    created.setCreatedAt(now);
                                    return created;
                                });
        share.setTitle(conversation.getTitle());
        share.setAudience(audience);
        share.setMessages(saved.stream().map(m -> copy(m, share.getId())).toList());
        share.setMessageCount(saved.size());
        share.setUpdatedAt(now);
        return response(shares.save(share), saved.size());
    }

    /** Changes who can open the link, without taking a new copy. */
    @Transactional
    public ShareLinkResponse changeAudience(String ownerId, String token, ShareAudience audience) {
        SharedChat share = owned(ownerId, token);
        share.setAudience(audience);
        return response(share, count(share));
    }

    @Transactional(readOnly = true)
    public ShareLinkResponse forConversation(String ownerId, UUID conversationId) {
        SharedChat share =
                shares.findByConversationIdAndOwnerId(conversationId, ownerId)
                        .orElseThrow(() -> new QueryException(ErrorCode.SHARE_NOT_FOUND));
        return response(share, count(share));
    }

    @Transactional(readOnly = true)
    public List<ShareLinkResponse> list(String ownerId) {
        return shares.findByOwnerIdOrderByUpdatedAtDesc(ownerId).stream()
                .map(share -> response(share, count(share)))
                .toList();
    }

    @Transactional
    public void revoke(String ownerId, String token) {
        shares.delete(owned(ownerId, token));
    }

    /** The shared chat behind a link, for anyone allowed to open it. */
    @Transactional(readOnly = true)
    public SharedChatView view(String token, boolean signedIn) {
        SharedChat share = openable(token, signedIn);
        return new SharedChatView(
                share.getTitle(), share.getAudience(), share.getUpdatedAt(), share.getMessages());
    }

    /** Copies a shared chat into the viewer's own chats, so they can ask follow-up questions. */
    @Transactional
    public ConversationSummary copyToOwnChats(String viewerId, String token) {
        SharedChat share = openable(token, true);
        return conversationStore.copy(viewerId, share.getTitle(), share.getMessages());
    }

    private SharedChat openable(String token, boolean signedIn) {
        SharedChat share =
                shares.findByToken(token)
                        .orElseThrow(() -> new QueryException(ErrorCode.SHARE_NOT_FOUND));
        if (share.getAudience() == ShareAudience.SIGNED_IN && !signedIn) {
            throw new QueryException(ErrorCode.SHARE_SIGN_IN_REQUIRED);
        }
        return share;
    }

    private SharedChat owned(String ownerId, String token) {
        return shares.findByTokenAndOwnerId(token, ownerId)
                .orElseThrow(() -> new QueryException(ErrorCode.SHARE_NOT_FOUND));
    }

    private int count(SharedChat share) {
        return (int) messages.countByConversationId(share.getConversationId());
    }

    private static ShareLinkResponse response(SharedChat share, int chatMessages) {
        return new ShareLinkResponse(
                share.getToken(),
                share.getConversationId(),
                share.getTitle(),
                share.getAudience(),
                share.getMessageCount(),
                chatMessages,
                share.getCreatedAt(),
                share.getUpdatedAt());
    }

    static String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return TOKEN_ENCODER.encodeToString(bytes);
    }

    private static SharedMessage copy(ConversationMessage message, UUID salt) {
        List<SourceChunk> sources =
                message.getSources() == null
                        ? null
                        : message.getSources().stream().map(s -> redact(s, salt)).toList();
        return new SharedMessage(
                message.getRole(),
                message.getContent(),
                sources,
                message.getCreatedAt(),
                message.getGrounding());
    }

    /**
     * Keeps the quoted passage, the file name and the page. The document and passage ids are
     * replaced by stand-ins that still group passages of one page, but open nothing.
     */
    static SourceChunk redact(SourceChunk source, UUID salt) {
        Map<String, Object> kept = new LinkedHashMap<>();
        Map<String, Object> metadata = source.metadata() == null ? Map.of() : source.metadata();
        if (metadata.get(SOURCE_KEY) instanceof String path && !path.isBlank()) {
            kept.put(SOURCE_KEY, path.substring(path.lastIndexOf('/') + 1));
        }
        if (metadata.get(PAGE_KEY) instanceof Number page) {
            kept.put(PAGE_KEY, page.intValue());
        }
        if (metadata.get(CITATION_KEY) instanceof Number citation) {
            kept.put(CITATION_KEY, citation.intValue());
        }
        kept.put(SHARED_KEY, true);
        return new SourceChunk(
                standIn(salt, source.documentId()),
                standIn(salt, source.chunkId()),
                source.chunkOrder(),
                source.content(),
                source.score(),
                kept);
    }

    private static UUID standIn(UUID salt, UUID id) {
        String name = salt + ":" + id;
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }
}
