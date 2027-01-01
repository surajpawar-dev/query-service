package com.suraj.groundly.query.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.suraj.groundly.query.config.ConversationProperties;
import com.suraj.groundly.query.dto.ChatScope;
import com.suraj.groundly.query.dto.QueryMode;
import com.suraj.groundly.query.entity.Conversation;
import com.suraj.groundly.query.repository.AnswerFeedbackRepository;
import com.suraj.groundly.query.repository.ConversationMessageRepository;
import com.suraj.groundly.query.repository.ConversationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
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

        assertThat(store.recordQuestion("asha", chat.getId(), "And the deposit?", null)).isEmpty();
        assertThat(chat.getTitle()).isEqualTo("Lease");
        Mockito.verify(messages, Mockito.never())
                .findByConversationIdOrderByPositionDesc(Mockito.any(), Mockito.any());
    }

    @Test
    void aChatKeepsTheScopeOfItsLatestQuestionAndReopensThere() {
        ConversationStore store = store(4);
        Conversation chat = chat("Lease");
        when(conversations.lockOwned(chat.getId(), "asha")).thenReturn(Optional.of(chat));
        when(conversations.findByIdAndOwnerId(chat.getId(), "asha")).thenReturn(Optional.of(chat));
        when(messages.lastPosition(chat.getId())).thenReturn(-1);
        UUID document = UUID.randomUUID();
        UUID collection = UUID.randomUUID();

        store.recordQuestion(
                "asha",
                chat.getId(),
                "What is the deposit?",
                new ChatScope(QueryMode.COLLECTION, List.of(document), collection));

        assertThat(store.get("asha", chat.getId()).scope())
                .isEqualTo(new ChatScope(QueryMode.COLLECTION, List.of(document), collection));

        store.recordQuestion(
                "asha",
                chat.getId(),
                "And in general?",
                new ChatScope(QueryMode.GENERAL, null, null));

        ChatScope general = store.get("asha", chat.getId()).scope();
        assertThat(general.mode()).isEqualTo(QueryMode.GENERAL);
        assertThat(general.documentIds()).isEmpty();
        assertThat(general.collectionId()).isNull();
    }

    @Test
    void aChatSavedBeforeScopesWereKeptOpensWithNoScope() {
        ConversationStore store = store(4);
        Conversation chat = chat("Lease");
        when(conversations.findByIdAndOwnerId(chat.getId(), "asha")).thenReturn(Optional.of(chat));

        assertThat(store.get("asha", chat.getId()).scope()).isNull();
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
