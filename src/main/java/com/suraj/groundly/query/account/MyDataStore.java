package com.suraj.groundly.query.account;

import com.suraj.groundly.query.repository.AnswerFeedbackRepository;
import com.suraj.groundly.query.repository.AnswerWatchRepository;
import com.suraj.groundly.query.repository.ConversationMessageRepository;
import com.suraj.groundly.query.repository.ConversationRepository;
import com.suraj.groundly.query.repository.DailyUsageRepository;
import com.suraj.groundly.query.repository.SavedAnswerRepository;
import com.suraj.groundly.query.repository.SharedChatRepository;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads and deletes everything this service keeps for one owner, in one transaction each. */
@Component
public class MyDataStore {

    private static final Logger log = LoggerFactory.getLogger(MyDataStore.class);

    private final ConversationRepository conversations;
    private final ConversationMessageRepository messages;
    private final AnswerFeedbackRepository feedback;
    private final SharedChatRepository shares;
    private final AnswerWatchRepository watches;
    private final SavedAnswerRepository savedAnswers;
    private final DailyUsageRepository usage;
    private final Clock clock;

    public MyDataStore(
            ConversationRepository conversations,
            ConversationMessageRepository messages,
            AnswerFeedbackRepository feedback,
            SharedChatRepository shares,
            AnswerWatchRepository watches,
            SavedAnswerRepository savedAnswers,
            DailyUsageRepository usage,
            Clock clock) {
        this.conversations = conversations;
        this.messages = messages;
        this.feedback = feedback;
        this.shares = shares;
        this.watches = watches;
        this.savedAnswers = savedAnswers;
        this.usage = usage;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MyDataExport export(String ownerId) {
        return new MyDataExport(
                clock.instant(),
                conversations.findAllByOwnerIdOrderByCreatedAtAsc(ownerId).stream()
                        .map(
                                chat ->
                                        MyDataExport.Chat.from(
                                                chat,
                                                messages.findByConversationIdOrderByPositionAsc(
                                                        chat.getId())))
                        .toList(),
                feedback.findAllByOwnerIdOrderByCreatedAtAsc(ownerId).stream()
                        .map(MyDataExport.Feedback::from)
                        .toList(),
                shares.findByOwnerIdOrderByUpdatedAtDesc(ownerId).stream()
                        .map(MyDataExport.Share::from)
                        .toList(),
                watches.findByOwnerIdOrderByCreatedAtDesc(ownerId).stream()
                        .map(MyDataExport.Watch::from)
                        .toList(),
                usage.findAllOwnedBy(ownerId).stream().map(MyDataExport.Usage::from).toList());
    }

    /** Deletes it all. Safe to call again. */
    @Transactional
    public MyDataDeletion delete(String ownerId) {
        int removedFeedback = feedback.deleteAllOwnedBy(ownerId);
        shares.deleteAllOwnedBy(ownerId);
        int removedChats = conversations.deleteAllOwnedBy(ownerId);
        int removedWatches = watches.deleteAllOwnedBy(ownerId);
        savedAnswers.deleteAllOwnedBy(ownerId);
        usage.deleteAllOwnedBy(ownerId);
        log.info(
                "Deleted the data of owner={} chats={} feedback={} watches={}",
                ownerId,
                removedChats,
                removedFeedback,
                removedWatches);
        return new MyDataDeletion(removedChats, removedFeedback, removedWatches);
    }
}
