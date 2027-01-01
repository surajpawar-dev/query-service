package com.suraj.groundly.query.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.suraj.groundly.query.dto.FeedbackRating;
import com.suraj.groundly.query.dto.FeedbackRequest;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.AnswerFeedback;
import com.suraj.groundly.query.entity.Conversation;
import com.suraj.groundly.query.entity.ConversationMessage;
import com.suraj.groundly.query.repository.AnswerFeedbackRepository;
import com.suraj.groundly.query.repository.ConversationMessageRepository;
import com.suraj.groundly.query.repository.ConversationRepository;
import com.suraj.groundly.query.savedanswer.SavedAnswerStore;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

class AnswerFeedbackStoreTest {

    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final ConversationMessageRepository messages =
            mock(ConversationMessageRepository.class);
    private final AnswerFeedbackRepository feedback = mock(AnswerFeedbackRepository.class);
    private final SavedAnswerStore savedAnswers = mock(SavedAnswerStore.class);
    private final AnswerFeedbackStore store =
            new AnswerFeedbackStore(
                    conversations,
                    messages,
                    feedback,
                    savedAnswers,
                    Clock.fixed(Instant.parse("2026-12-31T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void theTopScoreIsTheBestSourceScore() {
        assertThat(AnswerFeedbackStore.topScore(null)).isNull();
        assertThat(AnswerFeedbackStore.topScore(List.of())).isNull();
        assertThat(AnswerFeedbackStore.topScore(List.of(source(0.2), source(0.7), source(0.5))))
                .isEqualTo(0.7);
    }

    @Test
    void anAnswerWithNoQuestionBeforeItIsSavedWithAnEmptyQuestionAndNoSources() {
        Conversation chat = new Conversation();
        chat.setId(UUID.randomUUID());
        ConversationMessage answer = new ConversationMessage();
        answer.setId(UUID.randomUUID());
        answer.setConversationId(chat.getId());
        answer.setPosition(0);
        answer.setRole("assistant");
        answer.setContent("Hello.");
        when(conversations.existsByIdAndOwnerId(chat.getId(), "asha")).thenReturn(true);
        when(messages.findByIdAndConversationId(answer.getId(), chat.getId()))
                .thenReturn(Optional.of(answer));
        when(messages.findByConversationIdAndPosition(chat.getId(), -1))
                .thenReturn(Optional.empty());
        when(feedback.findByMessageId(answer.getId())).thenReturn(Optional.empty());
        when(feedback.save(ArgumentMatchers.any())).thenAnswer(call -> call.getArgument(0));

        var saved =
                store.rate(
                        "asha",
                        chat.getId(),
                        answer.getId(),
                        new FeedbackRequest(FeedbackRating.UP, "   "));

        assertThat(saved.question()).isEmpty();
        assertThat(saved.comment()).isNull();
        assertThat(saved.sources()).isEmpty();
        assertThat(saved.topScore()).isNull();
        assertThat(saved.createdAt()).isEqualTo(saved.updatedAt());
    }

    @Test
    void aMessageBeforeTheAnswerThatIsNotAQuestionIsNotUsedAsTheQuestion() {
        UUID chatId = UUID.randomUUID();
        ConversationMessage earlier = new ConversationMessage();
        earlier.setRole("assistant");
        earlier.setContent("Earlier answer");
        when(messages.findByConversationIdAndPosition(chatId, 2)).thenReturn(Optional.of(earlier));
        ConversationMessage answer = new ConversationMessage();
        answer.setId(UUID.randomUUID());
        answer.setConversationId(chatId);
        answer.setPosition(3);
        answer.setRole("assistant");
        answer.setContent("Yes.");
        when(conversations.existsByIdAndOwnerId(chatId, "asha")).thenReturn(true);
        when(messages.findByIdAndConversationId(answer.getId(), chatId))
                .thenReturn(Optional.of(answer));
        when(feedback.findByMessageId(answer.getId())).thenReturn(Optional.empty());
        when(feedback.save(ArgumentMatchers.any(AnswerFeedback.class)))
                .thenAnswer(call -> call.getArgument(0));

        var saved =
                store.rate(
                        "asha",
                        chatId,
                        answer.getId(),
                        new FeedbackRequest(FeedbackRating.DOWN, null));

        assertThat(saved.question()).isEmpty();
        verifyNoInteractions(savedAnswers);
    }

    @Test
    void aThumbsDownDropsTheSavedCopiesOfTheAnswer() {
        UUID chatId = UUID.randomUUID();
        ConversationMessage question = new ConversationMessage();
        question.setRole("user");
        question.setContent("When is rent due?");
        ConversationMessage answer = new ConversationMessage();
        answer.setId(UUID.randomUUID());
        answer.setConversationId(chatId);
        answer.setPosition(1);
        answer.setRole("assistant");
        answer.setContent("On Friday.");
        when(conversations.existsByIdAndOwnerId(chatId, "asha")).thenReturn(true);
        when(messages.findByIdAndConversationId(answer.getId(), chatId))
                .thenReturn(Optional.of(answer));
        when(messages.findByConversationIdAndPosition(chatId, 0)).thenReturn(Optional.of(question));
        when(feedback.findByMessageId(answer.getId())).thenReturn(Optional.empty());
        when(feedback.save(ArgumentMatchers.any(AnswerFeedback.class)))
                .thenAnswer(call -> call.getArgument(0));

        store.rate("asha", chatId, answer.getId(), new FeedbackRequest(FeedbackRating.DOWN, null));

        verify(savedAnswers).forget("asha", "When is rent due?");
    }

    private static SourceChunk source(double score) {
        return new SourceChunk(UUID.randomUUID(), UUID.randomUUID(), 0, "x", score, Map.of());
    }
}
