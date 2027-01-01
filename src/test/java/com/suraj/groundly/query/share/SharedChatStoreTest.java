package com.suraj.groundly.query.share;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.dto.SourceChunk;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SharedChatStoreTest {

    @Test
    void aSharedSourceKeepsOnlyThePassageFileNameAndPage() {
        UUID document = UUID.randomUUID();
        UUID chunk = UUID.randomUUID();
        SourceChunk source =
                new SourceChunk(
                        document,
                        chunk,
                        3,
                        "The fee is due on Friday.",
                        0.8,
                        Map.of(
                                "source", "tenants/asha/private/lease.pdf",
                                "pageNumber", 4,
                                "citation", 2,
                                "ownerEmail", "asha@example.com",
                                "storageKey", "bucket/key"));
        UUID salt = UUID.randomUUID();

        SourceChunk shared = SharedChatStore.redact(source, salt);

        assertThat(shared.content()).isEqualTo("The fee is due on Friday.");
        assertThat(shared.metadata())
                .containsOnlyKeys("source", "pageNumber", "citation", "shared")
                .containsEntry("source", "lease.pdf")
                .containsEntry("pageNumber", 4);
        assertThat(shared.documentId()).isNotEqualTo(document);
        assertThat(shared.chunkId()).isNotEqualTo(chunk);
        assertThat(SharedChatStore.redact(source, salt).documentId())
                .as("passages of one document still group together")
                .isEqualTo(shared.documentId());
        assertThat(SharedChatStore.redact(source, UUID.randomUUID()).documentId())
                .as("two links never share stand-in ids")
                .isNotEqualTo(shared.documentId());
    }

    @Test
    void tokensAreLongRandomAndSafeInALink() {
        String one = SharedChatStore.newToken();
        String two = SharedChatStore.newToken();

        assertThat(one).hasSize(32).matches("[A-Za-z0-9_-]+").isNotEqualTo(two);
    }
}
