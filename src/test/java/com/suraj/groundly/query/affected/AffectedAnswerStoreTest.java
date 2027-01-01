package com.suraj.groundly.query.affected;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AffectedAnswerStoreTest {

    private static final UUID DOCUMENT = UUID.randomUUID();

    private static SourceChunk source(UUID documentId, String content) {
        return new SourceChunk(documentId, UUID.randomUUID(), 0, content, 0.8, Map.of());
    }

    @Test
    void aChangedSentenceInAUsedPassageIsFoundWhateverTheSpacingAndCase() {
        List<String> changed = List.of("Employees may work remotely up to three days a week.");
        List<String> flat = changed.stream().map(AffectedAnswerStore::flat).toList();

        String hit =
                AffectedAnswerStore.changedPart(
                        List.of(
                                source(
                                        DOCUMENT,
                                        "Remote work guide EMPLOYEES may work   remotely up to three days a week. Approval first.")),
                        DOCUMENT,
                        flat,
                        changed,
                        "How many days can I work remotely? Up to three days a week.");

        assertThat(hit).isEqualTo(changed.get(0));
    }

    @Test
    void aChangedSentenceNextToThePartTheAnswerNeededDoesNotCount() {
        List<String> changed =
                List.of(
                        "Employees may work remotely up to three days a week.",
                        "Remote work needs a manager's approval before the first remote day.");
        List<String> flat = changed.stream().map(AffectedAnswerStore::flat).toList();
        List<SourceChunk> used =
                List.of(
                        source(
                                DOCUMENT,
                                "Remote work needs a manager's approval before the first remote day. "
                                        + "Employees may work remotely up to three days a week. "
                                        + "Expenses for home internet are paid monthly with the salary."));

        assertThat(
                        AffectedAnswerStore.changedPart(
                                used,
                                DOCUMENT,
                                flat,
                                changed,
                                "Is home internet paid? Yes, monthly with the salary."))
                .isNull();
        assertThat(
                        AffectedAnswerStore.changedPart(
                                used,
                                DOCUMENT,
                                flat,
                                changed,
                                "Does remote work need approval? Yes, a manager must approve it."))
                .isEqualTo(changed.get(1));
    }

    @Test
    void aPassageThatIsJustTheChangedSentenceCountsWhateverTheQuestion() {
        List<String> changed = List.of("Hotels up to 180 USD a night.");
        List<String> flat = changed.stream().map(AffectedAnswerStore::flat).toList();

        assertThat(
                        AffectedAnswerStore.changedPart(
                                List.of(source(DOCUMENT, "Hotels up to 180 USD a night.")),
                                DOCUMENT,
                                flat,
                                changed,
                                "Where do I stay?"))
                .isEqualTo(changed.get(0));
    }

    @Test
    void passagesFromOtherDocumentsOrWithoutTheSentenceDoNotCount() {
        List<String> changed = List.of("Hotels up to 180 USD a night.");
        List<String> flat = changed.stream().map(AffectedAnswerStore::flat).toList();

        assertThat(
                        AffectedAnswerStore.changedPart(
                                List.of(
                                        source(UUID.randomUUID(), "Hotels up to 180 USD a night."),
                                        source(DOCUMENT, "Book flights 14 days ahead.")),
                                DOCUMENT,
                                flat,
                                changed,
                                "Hotels up to 180 USD a night?"))
                .isNull();
        assertThat(AffectedAnswerStore.changedPart(null, DOCUMENT, flat, changed, "hotels"))
                .isNull();
    }

    @Test
    void theAnswerPreviewDropsMarkdownAndIsShortened() {
        assertThat(AffectedAnswerStore.preview("## Remote work\n**Three** days [1]"))
                .isEqualTo("Remote work Three days [1]");
        assertThat(AffectedAnswerStore.preview("word ".repeat(100)))
                .hasSizeLessThanOrEqualTo(AffectedAnswerStore.ANSWER_PREVIEW + 3)
                .endsWith("...");
    }
}
