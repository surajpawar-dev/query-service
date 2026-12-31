package com.suraj.rag.query.repository;

import com.suraj.rag.query.entity.ConversationMessage;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ConversationMessageRepository extends JpaRepository<ConversationMessage, UUID> {

    List<ConversationMessage> findByConversationIdOrderByPositionAsc(UUID conversationId);

    Optional<ConversationMessage> findByIdAndConversationId(UUID id, UUID conversationId);

    Optional<ConversationMessage> findByConversationIdAndPosition(
            UUID conversationId, int position);

    /** The newest messages first; the caller turns them back into reading order. */
    List<ConversationMessage> findByConversationIdOrderByPositionDesc(
            UUID conversationId, Pageable pageable);

    @Query(
            "select coalesce(max(m.position), -1) from ConversationMessage m"
                    + " where m.conversationId = :conversationId")
    int lastPosition(@Param("conversationId") UUID conversationId);
}
