package com.suraj.groundly.query.slack;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.GroundingLevel;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class SlackMessagesTest {

    static final SourceChunk HANDBOOK =
            new SourceChunk(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    3,
                    "Each employee gets 24 days of paid leave a year, in addition to public holidays.",
                    0.91,
                    Map.of("source", "handbook.pdf", "pageNumber", 15, "citation", 1));

    @Test
    void turnsMarkdownIntoSlacksFormatting() {
        assertThat(SlackMessages.toMrkdwn("**24 days** a year, see *the handbook*"))
                .isEqualTo("*24 days* a year, see _the handbook_");
        assertThat(SlackMessages.toMrkdwn("## Leave\n- Paid: 24\n- Sick: 10"))
                .isEqualTo("*Leave*\n\u2022 Paid: 24\n\u2022 Sick: 10");
        assertThat(SlackMessages.toMrkdwn("[the policy](https://intranet.example/leave)"))
                .isEqualTo("<https://intranet.example/leave|the policy>");
        assertThat(SlackMessages.toMrkdwn("~~old~~ new")).isEqualTo("~old~ new");
    }

    @Test
    void escapesSlacksMarkupCharactersSoTextCantPingOrLink() {
        assertThat(SlackMessages.toMrkdwn("A <!channel> & <@U123> ping"))
                .isEqualTo("A &lt;!channel&gt; &amp; &lt;@U123&gt; ping");
        assertThat(SlackMessages.toMrkdwn("[x](javascript:alert(1))"))
                .doesNotContain("<javascript");
    }

    @Test
    void splitsALongAnswerBetweenParagraphs() {
        String paragraph = "word ".repeat(400).strip();
        List<String> parts =
                SlackMessages.split(paragraph + "\n\n" + paragraph + "\n\n" + paragraph);
        assertThat(parts)
                .hasSize(3)
                .allSatisfy(
                        part ->
                                assertThat(part)
                                        .hasSizeLessThanOrEqualTo(SlackMessages.SECTION_LIMIT));
        assertThat(SlackMessages.split("x".repeat(6000))).hasSize(3);
    }

    @Test
    void anAnswerShowsTheQuestionCitationsSourcesAndGrounding() {
        SlackAnswer answer =
                new SlackAnswer(
                        "You get **24 days** of paid leave [1].",
                        List.of(HANDBOOK),
                        new Grounding(92, GroundingLevel.STRONG, 2, 2, List.of()));
        Map<String, Object> message =
                SlackMessages.answer(
                        answer, "How many leave days?", true, "https://groundly.example");
        String blocks = message.get(SlackMessages.BLOCKS).toString();

        assertThat(message.get(SlackMessages.TEXT)).isEqualTo("You get 24 days of paid leave [1].");
        assertThat(blocks)
                .contains("> How many leave days?")
                .contains("You get *24 days* of paid leave [1].")
                .contains("*[1]* handbook.pdf, page 15")
                .contains("_Each employee gets 24 days of paid leave a year")
                .contains(
                        ":large_green_circle: Backed by your documents  \u00b7  92/100  \u00b7  2 of 2 sentences found in the sources")
                .contains("<https://groundly.example|Open Groundly>");
    }

    @Test
    void anAnswerNotInTheDocumentsSaysSoWithoutAScore() {
        SlackAnswer answer =
                new SlackAnswer(
                        "I couldn't find that in your documents.", List.of(), Grounding.notFound());
        String blocks =
                SlackMessages.answer(answer, "q", false, "").get(SlackMessages.BLOCKS).toString();
        assertThat(blocks)
                .contains(":white_circle: Not in your documents")
                .doesNotContain("/100")
                .doesNotContain("Sources")
                .doesNotContain("> q");
        assertThat(SlackMessages.groundingLine(Grounding.notChecked())).isEmpty();
        assertThat(SlackMessages.groundingLine(null)).isEmpty();
        assertThat(
                        SlackMessages.groundingLine(
                                new Grounding(40, GroundingLevel.PARTIAL, 1, 1, List.of())))
                .endsWith("1 of 1 sentence found in the sources");
    }

    @Test
    void anEmptyAnswerStillSaysSomething() {
        Map<String, Object> message =
                SlackMessages.answer(new SlackAnswer(" ", List.of(), null), "q", false, null);
        assertThat(message.get(SlackMessages.TEXT)).isEqualTo(SlackMessages.NO_ANSWER);
    }

    @Test
    void sourcesWithoutACitationAreNumberedInOrderAndLongPassagesAreCut() {
        SourceChunk plain =
                new SourceChunk(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        0,
                        "a_b ".repeat(100),
                        0.5,
                        Map.of("source", "notes.txt"));
        String sources = SlackMessages.sourcesOf(List.of(plain));
        assertThat(sources).contains("*[1]* notes.txt").doesNotContain("page").contains("\u2026");
        assertThat(SlackMessages.sourcesOf(List.of())).isEmpty();
    }

    @Test
    void failuresAreToldPlainly() {
        assertThat(SlackMessages.failureOf(new TimeoutException()))
                .isEqualTo(SlackMessages.TIMED_OUT);
        assertThat(SlackMessages.failureOf(new RuntimeException(new SlackSetupException("no key"))))
                .isEqualTo(SlackMessages.SETUP_PROBLEM);
        assertThat(SlackMessages.failureOf(new QueryException(ErrorCode.QUESTION_LIMIT_REACHED)))
                .isEqualTo(SlackMessages.LIMIT_REACHED);
        assertThat(SlackMessages.failureOf(new QueryException(ErrorCode.QUESTION_TOO_LONG)))
                .isEqualTo(SlackMessages.TOO_LONG);
        assertThat(SlackMessages.failureOf(new IllegalStateException("database down")))
                .isEqualTo(SlackMessages.FAILED);
    }
}
