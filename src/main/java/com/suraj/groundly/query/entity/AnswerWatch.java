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

/** A question a person watches, with its latest answer and, after a change, the one before. */
@Getter
@Setter
@Entity
@Table(name = "answer_watches")
public class AnswerWatch {

    @Id private UUID id;

    @Column(name = "owner_id", nullable = false)
    private String ownerId;

    @Column(nullable = false)
    private String question;

    @Column(nullable = false)
    private String mode;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "document_ids")
    private List<UUID> documentIds;

    @Column(nullable = false)
    private String answer;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<SourceChunk> sources;

    @JdbcTypeCode(SqlTypes.JSON)
    private Grounding grounding;

    @Column(nullable = false)
    private String fingerprint;

    @Column(name = "previous_answer")
    private String previousAnswer;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "previous_sources")
    private List<SourceChunk> previousSources;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "previous_grounding")
    private Grounding previousGrounding;

    @Column(name = "changed_at")
    private Instant changedAt;

    @Column(nullable = false)
    private boolean seen;

    @Column(name = "checked_at", nullable = false)
    private Instant checkedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
