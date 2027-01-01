package com.suraj.groundly.query.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CitationsTest {

    private static final UUID HANDBOOK = UUID.randomUUID();
    private static final UUID POLICY = UUID.randomUUID();

    @Test
    void passagesFromTheSamePageShareOneNumber() {
        List<SourceChunk> numbered =
                Citations.number(
                        List.of(
                                source(HANDBOOK, 2),
                                source(POLICY, 2),
                                source(HANDBOOK, 2),
                                source(HANDBOOK, 3)));

        assertThat(numbered)
                .extracting(source -> source.metadata().get(Citations.CITATION))
                .containsExactly(1, 2, 1, 3);
        assertThat(Citations.byCitation(numbered)).containsOnlyKeys(1, 2, 3);
        assertThat(Citations.byCitation(numbered).get(1)).hasSize(2);
    }

    @Test
    void passagesWithoutPagesKeepTheirOwnNumbers() {
        SourceChunk first = new SourceChunk(HANDBOOK, UUID.randomUUID(), 0, "one", 0.9, null);
        SourceChunk second = new SourceChunk(HANDBOOK, UUID.randomUUID(), 1, "two", 0.8, Map.of());

        List<SourceChunk> numbered = Citations.number(List.of(first, second, first));

        assertThat(numbered)
                .extracting(source -> source.metadata().get(Citations.CITATION))
                .containsExactly(1, 2, 1);
    }

    @Test
    void theOtherDetailsOfASourceAreKept() {
        SourceChunk source =
                new SourceChunk(
                        HANDBOOK,
                        UUID.randomUUID(),
                        4,
                        "text",
                        0.7,
                        Map.of("pageNumber", 9, "source", "abc/handbook.pdf"));

        SourceChunk numbered = Citations.number(List.of(source)).get(0);

        assertThat(numbered.metadata())
                .containsEntry("pageNumber", 9)
                .containsEntry("source", "abc/handbook.pdf");
        assertThat(numbered.content()).isEqualTo("text");
        assertThat(numbered.chunkOrder()).isEqualTo(4);
        assertThat(Citations.fileNameOf(numbered)).isEqualTo("handbook.pdf");
    }

    @Test
    void aSourceWithoutAPathIsNamedByItsDocument() {
        SourceChunk source =
                new SourceChunk(HANDBOOK, UUID.randomUUID(), 0, "t", 1, Map.of("source", " "));

        assertThat(Citations.fileNameOf(source)).isEqualTo("document " + HANDBOOK);
        assertThat(Citations.citationOf(source)).isZero();
        assertThat(Citations.pageOf(new SourceChunk(HANDBOOK, null, 0, "t", 1, null))).isNull();
    }

    private static SourceChunk source(UUID documentId, int page) {
        return new SourceChunk(
                documentId, UUID.randomUUID(), page, "text", 0.5, Map.of("pageNumber", page));
    }
}
