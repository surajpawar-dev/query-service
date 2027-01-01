package com.suraj.groundly.query.grounding;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.GroundingLevel;
import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GroundingScorerTest {

    private static final SourceChunk LEAVE =
            passage(
                    "Full-time employees get 24 days of paid leave each year. Up to 5 unused days"
                            + " can be carried over to the next year.");
    private static final SourceChunk TRAVEL =
            passage("Flights over six hours may be booked in business class with approval.");

    private final GroundingScorer scorer = new GroundingScorer();

    @Test
    void anAnswerTakenFromThePassagesIsStrong() {
        Grounding grounding =
                scorer.score(
                        "Full-time employees get 24 days of paid leave each year [1]. You can carry"
                                + " over up to 5 unused days [1].",
                        List.of(LEAVE, TRAVEL));

        assertThat(grounding.level()).isEqualTo(GroundingLevel.STRONG);
        assertThat(grounding.score()).isGreaterThanOrEqualTo(70);
        assertThat(grounding.supportedSentences()).isEqualTo(2);
        assertThat(grounding.checkedSentences()).isEqualTo(2);
        assertThat(grounding.unsupported()).isEmpty();
    }

    @Test
    void anAnswerThatGoesBeyondThePassagesIsWeakAndNamesWhatIsNotBacked() {
        Grounding grounding =
                scorer.score(
                        "The company offers a generous pension scheme. Health insurance covers"
                                + " dental treatment for families.",
                        List.of(LEAVE));

        assertThat(grounding.level()).isEqualTo(GroundingLevel.WEAK);
        assertThat(grounding.supportedSentences()).isZero();
        assertThat(grounding.unsupported()).hasSize(2);
    }

    @Test
    void aMixedAnswerIsPartial() {
        Grounding grounding =
                scorer.score(
                        "Employees get 24 days of paid leave each year. Managers also get a"
                                + " company car and a phone.",
                        List.of(LEAVE));

        assertThat(grounding.level()).isEqualTo(GroundingLevel.PARTIAL);
        assertThat(grounding.unsupported())
                .containsExactly("Managers also get a company car and a phone.");
    }

    @Test
    void citationsMarkupAndCodeDoNotCountAsWords() {
        assertThat(GroundingScorer.sentences("**Leave** is 24 days [1][2].\n- Carry over 5 [1]"))
                .containsExactly("Leave is 24 days.", "Carry over 5");
        assertThat(GroundingScorer.sentences("Run this:\n```\nrm -rf build\n```\nDone."))
                .containsExactly("Run this:", "Done.");
    }

    @Test
    void pluralsMatchTheirSingular() {
        assertThat(GroundingScorer.words("Claims and approvals")).contains("claim", "approval");
    }

    @Test
    void anAnswerInAnotherScriptThanThePassagesIsNotChecked() {
        Grounding grounding =
                scorer.score("कर्मचारियों को हर साल 24 दिन की छुट्टी मिलती है।", List.of(LEAVE));

        assertThat(grounding.level()).isEqualTo(GroundingLevel.NOT_CHECKED);
        assertThat(grounding.score()).isNull();
    }

    @Test
    void aVeryShortAnswerIsNotChecked() {
        assertThat(scorer.score("Yes.", List.of(LEAVE)).level())
                .isEqualTo(GroundingLevel.NOT_CHECKED);
    }

    @Test
    void nothingToCompareGivesNoScore() {
        assertThat(scorer.score("", List.of(LEAVE))).isNull();
        assertThat(scorer.score("Employees get leave.", List.of())).isNull();
    }

    @Test
    void passagesMatchAQuestionWhenTheyShareAContentWord() {
        assertThat(scorer.matches("How many days of leave do I get?", List.of(LEAVE))).isTrue();
        assertThat(scorer.matches("What is the parental leave policy?", List.of(TRAVEL))).isFalse();
        assertThat(scorer.matches("Anything?", List.of())).isFalse();
    }

    @Test
    void aQuestionInAnotherScriptOrWithNoContentWordsGetsTheBenefitOfTheDoubt() {
        assertThat(scorer.matches("छुट्टी कितनी है?", List.of(TRAVEL))).isTrue();
        assertThat(scorer.matches("Why?", List.of(TRAVEL))).isTrue();
    }

    private static SourceChunk passage(String text) {
        return new SourceChunk(UUID.randomUUID(), UUID.randomUUID(), 0, text, 0.9, Map.of());
    }
}
