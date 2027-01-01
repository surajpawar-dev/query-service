package com.suraj.groundly.query.repository;

import com.suraj.groundly.query.entity.SharedChat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SharedChatRepository extends JpaRepository<SharedChat, UUID> {

    Optional<SharedChat> findByToken(String token);

    Optional<SharedChat> findByConversationIdAndOwnerId(UUID conversationId, String ownerId);

    Optional<SharedChat> findByTokenAndOwnerId(String token, String ownerId);

    List<SharedChat> findByOwnerIdOrderByUpdatedAtDesc(String ownerId);
}
