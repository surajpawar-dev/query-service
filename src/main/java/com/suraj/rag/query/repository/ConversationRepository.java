package com.suraj.rag.query.repository;

import com.suraj.rag.query.entity.Conversation;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    Page<Conversation> findByOwnerId(String ownerId, Pageable pageable);

    Optional<Conversation> findByIdAndOwnerId(UUID id, String ownerId);

    boolean existsByIdAndOwnerId(UUID id, String ownerId);

    /** Locks the chat, so two questions asked at once are saved one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Conversation c where c.id = :id and c.ownerId = :ownerId")
    Optional<Conversation> lockOwned(@Param("id") UUID id, @Param("ownerId") String ownerId);
}
