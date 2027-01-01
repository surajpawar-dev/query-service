package com.suraj.groundly.query.entity;

import com.suraj.groundly.query.dto.ShareAudience;
import com.suraj.groundly.query.dto.SharedMessage;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A read-only copy of a chat that a link opens. */
@Getter
@Setter
@Entity
@Table(name = "shared_chats")
public class SharedChat {

    @Id private UUID id;

    @Column(nullable = false)
    private String token;

    @Column(name = "owner_id", nullable = false)
    private String ownerId;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(nullable = false)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ShareAudience audience;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<SharedMessage> messages;

    @Column(name = "message_count", nullable = false)
    private int messageCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
