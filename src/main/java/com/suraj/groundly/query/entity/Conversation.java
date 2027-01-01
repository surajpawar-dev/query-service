package com.suraj.groundly.query.entity;

import com.suraj.groundly.query.dto.QueryMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One saved chat. Its messages are stored separately, in order. */
@Getter
@Setter
@Entity
@Table(name = "conversations")
public class Conversation {

    @Id private UUID id;

    @Column(name = "owner_id", nullable = false)
    private String ownerId;

    @Column(nullable = false)
    private String title;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Where the chat last looked for its answers; empty for chats saved before this was kept. */
    @Enumerated(EnumType.STRING)
    @Column(name = "scope_mode")
    private QueryMode scopeMode;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "scope_document_ids")
    private List<UUID> scopeDocumentIds;

    @Column(name = "scope_collection_id")
    private UUID scopeCollectionId;

    @Version private long version;
}
