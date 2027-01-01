package com.suraj.groundly.query.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.suraj.groundly.query.config.ConversationProperties;
import com.suraj.groundly.query.entity.Conversation;
import com.suraj.groundly.query.repository.AnswerFeedbackRepository;
import com.suraj.groundly.query.repository.ConversationMessageRepository;
import com.suraj.groundly.query.repository.ConversationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ConversationStoreTest {

    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final ConversationMessageRepository messages =
            mock(ConversationMessageRepository.class);

    @Test
    void aLongFirstQuestionIsShortenedForTheTitle() {
        String question = "word ".repeat(30);

        String title = ConversationStore.autoTitle(question);

        assertThat(title).hasSize(ConversationStore.AUTO_TITLE_LENGTH).endsWith("...");
        assertThat(ConversationStore.autoTitle("  What   is due?\n")).isEqualTo("What is due?");
    }

    @Test
    void withHistoryTurnedOffNoEarlierMessagesAreRead() {
        ConversationStore store = store(0);
        Conversation chat = chat("Lease");
        when(conversations.lockOwned(chat.getId(), "asha")).thenReturn(Optional.of(chat));
        when(messages.lastPosition(chat.getId())).thenReturn(-1);

        assertThat(store.recordQuestion("asha", chat.getId(), "And the deposit?")).isEmpty();
        assertThat(chat.getTitle()).isEqualTo("Lease");
        Mockito.verify(messages, Mockito.never())
                .findByConversationIdOrderByPositionDesc(Mockito.any(), Mockito.any());
    }

    @Test
    void anAnswerForAMissingChatIsRefused() {
        UUID id = UUID.randomUUID();
        when(conversations.lockOwned(id, "asha")).thenReturn(Optional.empty());
        ConversationStore store = store(4);

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> store.recordAnswer("asha", id, "Yes.", null, null))
                .isInstanceOf(ConversationNotFoundException.class);
        verifyNoInteractions(messages);
    }

    private ConversationStore store(int historySize) {
        return new ConversationStore(
                conversations,
                messages,
                mock(AnswerFeedbackRepository.class),
                new ConversationProperties(historySize, 2, 10),
                Clock.fixed(Instant.parse("2026-12-31T10:00:00Z"), ZoneOffset.UTC));
    }

    private static Conversation chat(String title) {
        Conversation chat = new Conversation();
        chat.setId(UUID.randomUUID());
        chat.setOwnerId("asha");
        chat.setTitle(title);
        return chat;
    }
}
