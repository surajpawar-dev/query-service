package com.suraj.groundly.query.repository;

import com.suraj.groundly.query.entity.Conversation;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    Page<Conversation> findByOwnerId(String ownerId, Pageable pageable);

    List<Conversation> findAllByOwnerIdOrderByCreatedAtAsc(String ownerId);

    /** Messages, feedback and shared links go with each chat through the database's cascades. */
    @Modifying
    @Query("delete from Conversation x where x.ownerId = :ownerId")
    int deleteAllOwnedBy(@Param("ownerId") String ownerId);

    Optional<Conversation> findByIdAndOwnerId(UUID id, String ownerId);

    boolean existsByIdAndOwnerId(UUID id, String ownerId);

    /**
     * The person's chats whose title or any message contains the pattern, newest activity first.
     * The pattern is already lower case and wrapped in wildcards, with its own wildcards escaped.
     */
    @Query(
            "select c from Conversation c where c.ownerId = :ownerId and ("
                    + "lower(c.title) like :pattern escape '\\'"
                    + " or exists (select 1 from ConversationMessage m where m.conversationId = c.id"
                    + " and lower(m.content) like :pattern escape '\\'))"
                    + " order by c.updatedAt desc")
    List<Conversation> search(
            @Param("ownerId") String ownerId, @Param("pattern") String pattern, Pageable pageable);

    /** Locks the chat, so two questions asked at once are saved one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Conversation c where c.id = :id and c.ownerId = :ownerId")
    Optional<Conversation> lockOwned(@Param("id") UUID id, @Param("ownerId") String ownerId);
}
