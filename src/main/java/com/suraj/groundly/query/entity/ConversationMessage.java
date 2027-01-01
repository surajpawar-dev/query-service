package com.suraj.groundly.query.entity;

import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.SourceChunk;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A question or an answer in a saved chat. Answers keep the sources they were built from. */
@Getter
@Setter
@Entity
@Table(name = "conversation_messages")
public class ConversationMessage {

    @Id private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false)
    private String role;

    @Column(nullable = false)
    private String content;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<SourceChunk> sources;

    /** For an answer from the documents, how well they back it. */
    @JdbcTypeCode(SqlTypes.JSON)
    private Grounding grounding;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
