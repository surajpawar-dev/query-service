package com.suraj.groundly.query.repository;

import com.suraj.groundly.query.entity.ConversationMessage;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ConversationMessageRepository extends JpaRepository<ConversationMessage, UUID> {

    List<ConversationMessage> findByConversationIdOrderByPositionAsc(UUID conversationId);

    long countByConversationId(UUID conversationId);

    Optional<ConversationMessage> findByIdAndConversationId(UUID id, UUID conversationId);

    Optional<ConversationMessage> findByConversationIdAndPosition(
            UUID conversationId, int position);

    /** The newest messages first; the caller turns them back into reading order. */
    List<ConversationMessage> findByConversationIdOrderByPositionDesc(
            UUID conversationId, Pageable pageable);

    /** Messages in these chats that contain the pattern, newest first within each chat. */
    @Query(
            "select m from ConversationMessage m where m.conversationId in :conversationIds"
                    + " and lower(m.content) like :pattern escape '\\'"
                    + " order by m.position desc")
    List<ConversationMessage> findMatching(
            @Param("conversationIds") Collection<UUID> conversationIds,
            @Param("pattern") String pattern);

    @Query(
            "select coalesce(max(m.position), -1) from ConversationMessage m"
                    + " where m.conversationId = :conversationId")
    int lastPosition(@Param("conversationId") UUID conversationId);

    /**
     * The person's answers whose sources include the document, newest first. {@code probe} is a
     * JSON list such as {@code [{"documentId":"..."}]}.
     */
    @Query(
            value =
                    "select m.* from conversation_messages m"
                            + " join conversations c on c.id = m.conversation_id"
                            + " where c.owner_id = :ownerId and m.role = 'assistant'"
                            + " and m.sources @> cast(:probe as jsonb)"
                            + " order by m.created_at desc limit :limit",
            nativeQuery = true)
    List<ConversationMessage> findAnswersCiting(
            @Param("ownerId") String ownerId,
            @Param("probe") String probe,
            @Param("limit") int limit);
}
