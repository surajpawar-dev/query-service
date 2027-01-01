package com.suraj.groundly.query.grounding;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextMatchTest {

    @Test
    void numbersInDigitsAndWordsAreFoundOnce() {
        assertThat(TextMatch.numbers("Up to three days, or 3.0 days, within 1,500 dollars"))
                .containsExactly("3", "1500");
        assertThat(TextMatch.numbers("No numbers here")).isEmpty();
    }

    @Test
    void negationIsFoundInPlainAndShortForms() {
        assertThat(TextMatch.negated("Taxis are not paid")).isTrue();
        assertThat(TextMatch.negated("You can't claim taxis")).isTrue();
        assertThat(TextMatch.negated("You never need a receipt")).isTrue();
        assertThat(TextMatch.negated("Notes are kept")).isFalse();
    }

    @Test
    void termsLeaveOutNumbersAndCommonWords() {
        assertThat(TextMatch.terms("Employees may work 3 days every week"))
                .containsExactlyInAnyOrder("employee", "work", "days", "week");
    }

    @Test
    void anLyEndingMatchesItsRoot() {
        assertThat(TextMatch.words("paid monthly")).contains("month");
        assertThat(TextMatch.words("claims")).containsExactly("claim");
    }

    @Test
    void listMarkersGoButNumbersInASentenceStay() {
        assertThat(TextMatch.sentences("- 3 days a week.\n2. Five days [1]."))
                .containsExactly("3 days a week.", "Five days.");
    }
}
