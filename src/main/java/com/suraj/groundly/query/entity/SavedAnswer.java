package com.suraj.groundly.query.entity;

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

/** An answer kept for a while, to give again when the same person asks the same question. */
@Getter
@Setter
@Entity
@Table(name = "saved_answers")
public class SavedAnswer {

    @Id private UUID id;

    @Column(name = "owner_id", nullable = false)
    private String ownerId;

    @Column(name = "cache_key", nullable = false)
    private String cacheKey;

    @Column(name = "question_hash", nullable = false)
    private String questionHash;

    @Column(nullable = false)
    private String question;

    @Column(nullable = false)
    private String answer;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<SourceChunk> sources;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
}
