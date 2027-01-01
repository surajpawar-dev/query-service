package com.suraj.groundly.query.claims;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ClaimCheckerTest {

    private static final SourceChunk POLICY =
            new SourceChunk(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    3,
                    "Remote work policy. Employees may work remotely up to three days a week."
                            + " Remote work needs a manager's approval. Equipment is not reimbursed.",
                    0.8,
                    Map.of("source", "uploads/remote-work.html", "pageNumber", 2));

    private final ClaimChecker checker = new ClaimChecker();

    @Test
    void aSentenceTheDocumentSaysIsSupportedWithItsQuote() {
        ClaimResult result =
                checker.check(0, "Remote work needs approval from your manager.", List.of(POLICY));

        assertThat(result.verdict()).isEqualTo(ClaimVerdict.SUPPORTED);
        assertThat(result.reason()).isEqualTo(ClaimChecker.REASON_SAME);
        assertThat(result.source().quote()).isEqualTo("Remote work needs a manager's approval.");
        assertThat(result.source().fileName()).isEqualTo("remote-work.html");
        assertThat(result.source().page()).isEqualTo(2);
        assertThat(result.source().documentId()).isEqualTo(POLICY.documentId());
    }

    @Test
    void aDifferentNumberOnTheSamePointIsAContradiction() {
        ClaimResult result =
                checker.check(1, "Employees may work remotely five days a week.", List.of(POLICY));

        assertThat(result.verdict()).isEqualTo(ClaimVerdict.CONTRADICTED);
        assertThat(result.reason()).isEqualTo("The document says 3, not 5.");
        assertThat(result.source().quote())
                .isEqualTo("Employees may work remotely up to three days a week.");
    }

    @Test
    void digitsAndNumberWordsAreTheSameNumber() {
        ClaimResult result =
                checker.check(0, "Employees can work remotely 3 days a week.", List.of(POLICY));

        assertThat(result.verdict()).isEqualTo(ClaimVerdict.SUPPORTED);
    }

    @Test
    void sayingTheOppositeIsAContradiction() {
        ClaimResult result = checker.check(0, "Equipment is reimbursed.", List.of(POLICY));

        assertThat(result.verdict()).isEqualTo(ClaimVerdict.CONTRADICTED);
        assertThat(result.reason()).isEqualTo(ClaimChecker.REASON_OPPOSITE);
    }

    @Test
    void aSentenceNoPassageCoversIsNotFound() {
        ClaimResult result =
                checker.check(2, "The office canteen serves lunch at noon.", List.of(POLICY));

        assertThat(result.verdict()).isEqualTo(ClaimVerdict.NOT_FOUND);
        assertThat(result.reason()).isEqualTo(ClaimChecker.REASON_NOT_FOUND);
        assertThat(result.source()).isNull();
    }

    @Test
    void nothingFoundIsNotFound() {
        assertThat(checker.check(0, "Remote work needs approval.", List.of()).verdict())
                .isEqualTo(ClaimVerdict.NOT_FOUND);
    }

    @Test
    void aGreetingIsNotChecked() {
        ClaimResult result = checker.check(0, "Hi team,", List.of(POLICY));

        assertThat(result.verdict()).isEqualTo(ClaimVerdict.NOT_CHECKED);
        assertThat(result.source()).isNull();
    }

    @Test
    void wordsSpreadOverTwoSentencesOfOnePassageStillCount() {
        ClaimResult result =
                checker.check(
                        0,
                        "The remote work policy needs a manager's approval for employees.",
                        List.of(POLICY));

        assertThat(result.verdict()).isEqualTo(ClaimVerdict.SUPPORTED);
    }

    @Test
    void theSameNumbersAndNoNegationMeanNoConflict() {
        assertThat(
                        ClaimChecker.conflict(
                                "Claims close after 30 days.", "Claims close after 30 days."))
                .isNull();
        assertThat(ClaimChecker.conflict("You cannot claim taxis.", "Taxis can't be claimed."))
                .isNull();
    }
}
