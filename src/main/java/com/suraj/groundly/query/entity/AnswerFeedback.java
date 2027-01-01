package com.suraj.groundly.query.entity;

import com.suraj.groundly.query.dto.FeedbackRating;
import com.suraj.groundly.query.dto.SourceChunk;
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

@Getter
@Setter
@Entity
@Table(name = "answer_feedback")
public class AnswerFeedback {

    @Id private UUID id;

    @Column(name = "message_id", nullable = false)
    private UUID messageId;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(name = "owner_id", nullable = false)
    private String ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FeedbackRating rating;

    private String comment;

    @Column(nullable = false)
    private String question;

    @Column(nullable = false)
    private String answer;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<SourceChunk> sources;

    @Column(name = "top_score")
    private Double topScore;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
