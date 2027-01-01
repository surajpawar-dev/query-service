package com.suraj.groundly.query.watch;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AnswerFingerprintTest {

    private static SourceChunk passage(String content) {
        return new SourceChunk(UUID.randomUUID(), UUID.randomUUID(), 0, content, 0.7, Map.of());
    }

    @Test
    void theSameTextGivesTheSameFingerprintWhateverTheFileOrOrder() {
        String one =
                AnswerFingerprint.ofSources(
                        List.of(passage("Three days a week."), passage("Hotels up to 180 USD.")));
        String other =
                AnswerFingerprint.ofSources(
                        List.of(passage("hotels up to 180  USD."), passage("Three days a week.")));

        assertThat(one).isEqualTo(other);
    }

    @Test
    void newChangedOrMissingTextChangesIt() {
        String before = AnswerFingerprint.ofSources(List.of(passage("Three days a week.")));

        assertThat(AnswerFingerprint.ofSources(List.of(passage("Five days a week."))))
                .isNotEqualTo(before);
        assertThat(
                        AnswerFingerprint.ofSources(
                                List.of(passage("Three days a week."), passage("Approval first."))))
                .isNotEqualTo(before);
        assertThat(AnswerFingerprint.ofSources(List.of()))
                .isNotEqualTo(before)
                .isEqualTo(AnswerFingerprint.ofSources(null));
    }

    @Test
    void answersAreTheSameWhenOnlyCaseSpacingOrCitationNumbersDiffer() {
        assertThat(
                        AnswerFingerprint.sameAnswer(
                                "Up to three days a week [1].", "up to three  days a week [2]"))
                .isTrue();
        assertThat(AnswerFingerprint.sameAnswer("Up to three days [1, 2].", "Up to three days"))
                .isTrue();
        assertThat(AnswerFingerprint.sameAnswer("Up to three days.", "Up to five days.")).isFalse();
    }
}
