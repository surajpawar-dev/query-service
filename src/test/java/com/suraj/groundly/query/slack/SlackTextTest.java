package com.suraj.groundly.query.slack;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SlackTextTest {

    @Test
    void readsAFormBody() {
        assertThat(SlackText.form("command=%2Fgroundly&text=leave+days%3F&flag&=x&text=second"))
                .containsEntry("command", "/groundly")
                .containsEntry("text", "leave days?")
                .containsEntry("flag", "");
        assertThat(SlackText.form(null)).isEmpty();
        assertThat(SlackText.form("")).isEmpty();
    }

    @Test
    void takesMentionsOutOfAMessageAndUndoesSlacksEscapes() {
        assertThat(
                        SlackText.withoutMentions(
                                "<@U0APP>   what is the <https://x.example|refund> window &amp; fee &lt;3?"))
                .isEqualTo("what is the refund window & fee <3?");
        assertThat(SlackText.withoutMentions("<@U0APP|groundly> see <https://x.example/a>"))
                .isEqualTo("see https://x.example/a");
        assertThat(SlackText.withoutMentions("<@U0APP>")).isEmpty();
        assertThat(SlackText.withoutMentions(null)).isEmpty();
    }
}
