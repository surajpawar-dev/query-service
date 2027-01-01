package com.suraj.groundly.query.savedanswer;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.dto.QueryMode;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SavedAnswerKeyTest {

    private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID SECOND = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Test
    void caseSpacingAndEndPunctuationDoNotMakeANewQuestion() {
        SavedAnswerKey asked = key("When is rent due?", QueryMode.ALL_DOCUMENTS, 5, true, null);
        SavedAnswerKey again = key("  when IS   rent due ?! ", null, 5, true, List.of());

        assertThat(again).isEqualTo(asked);
        assertThat(asked.cacheKey()).hasSize(64).doesNotContain("rent");
        assertThat(SavedAnswerKey.normalize("When  is\trent due??")).isEqualTo("when is rent due");
        assertThat(SavedAnswerKey.normalize(null)).isEmpty();
    }

    @Test
    void documentsCountWhateverTheirOrder() {
        assertThat(key("Q", QueryMode.SPECIFIC, 5, true, List.of(SECOND, FIRST, FIRST)))
                .isEqualTo(key("Q", QueryMode.SPECIFIC, 5, true, List.of(FIRST, SECOND)));
        assertThat(key("Q", QueryMode.SPECIFIC, 5, true, List.of(FIRST)).cacheKey())
                .isNotEqualTo(key("Q", QueryMode.SPECIFIC, 5, true, List.of(SECOND)).cacheKey());
    }

    @Test
    void anythingThatChangesTheAnswerMakesANewKeyButTheSameQuestion() {
        SavedAnswerKey asked = key("Q", QueryMode.ALL_DOCUMENTS, 5, true, null);

        for (SavedAnswerKey other :
                List.of(
                        key("Q", QueryMode.GENERAL, 5, true, null),
                        key("Q", QueryMode.ALL_DOCUMENTS, 3, true, null),
                        key("Q", QueryMode.ALL_DOCUMENTS, 5, false, null))) {
            assertThat(other.cacheKey()).isNotEqualTo(asked.cacheKey());
            assertThat(other.questionHash()).isEqualTo(asked.questionHash());
        }
        assertThat(SavedAnswerKey.questionHash("q?")).isEqualTo(asked.questionHash());
    }

    private static SavedAnswerKey key(
            String question, QueryMode mode, int topK, boolean sources, List<UUID> documents) {
        return SavedAnswerKey.of(question, mode, topK, sources, documents);
    }
}
