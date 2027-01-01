package com.suraj.groundly.query.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.suraj.groundly.query.repository.ConversationMessageRepository;
import com.suraj.groundly.query.repository.ConversationRepository;
import org.junit.jupiter.api.Test;

class ConversationSearchTest {

    @Test
    void aSnippetKeepsTheTextAroundTheMatchOnOneLine() {
        String before = "a".repeat(100);
        String after = "b".repeat(100);

        String snippet =
                ConversationSearch.snippet(before + "\n\nThe  Due date\n" + after, "due date");

        assertThat(snippet).startsWith("...").endsWith("...").contains("The Due date");
        assertThat(snippet.length())
                .isLessThanOrEqualTo(
                        2 * ConversationSearch.SNIPPET_CONTEXT + "due date".length() + 6);
        assertThat(ConversationSearch.snippet("Short text", "short")).isEqualTo("Short text");
    }

    @Test
    void markdownMarksAreLeftOutOfTheSnippet() {
        assertThat(ConversationSearch.snippet("## Retry\n\nA **retry** uses `sleep`.", "retry"))
                .isEqualTo("Retry A retry uses sleep .");
    }

    @Test
    void wildcardsInTheWordsMatchThemselves() {
        assertThat(ConversationSearch.escape("50%_off\\")).isEqualTo("50\\%\\_off\\\\");
    }

    @Test
    void blankWordsFindNothingWithoutAQuery() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        ConversationMessageRepository messages = mock(ConversationMessageRepository.class);

        assertThat(new ConversationSearch(conversations, messages).search("asha", "  \n ", 20))
                .isEmpty();
        verifyNoInteractions(conversations, messages);
    }
}
