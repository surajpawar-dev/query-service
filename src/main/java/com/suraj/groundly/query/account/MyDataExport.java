package com.suraj.groundly.query.account;

import com.suraj.groundly.query.entity.AnswerFeedback;
import com.suraj.groundly.query.entity.AnswerWatch;
import com.suraj.groundly.query.entity.Conversation;
import com.suraj.groundly.query.entity.ConversationMessage;
import com.suraj.groundly.query.entity.DailyUsage;
import com.suraj.groundly.query.entity.SharedChat;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What this service keeps about one person, for "download my data": chats with every message,
 * answer feedback, shared links (without their secret part), watched questions and daily counts.
 * Saved answers are a cache of the chats and are left out.
 */
public record MyDataExport(
        Instant exportedAt,
        List<Chat> chats,
        List<Feedback> feedback,
        List<Share> sharedLinks,
        List<Watch> watchedQuestions,
        List<Usage> dailyQuestions) {

    public record Chat(
            UUID id, String title, Instant createdAt, Instant updatedAt, List<Message> messages) {

        public static Chat from(Conversation chat, List<ConversationMessage> messages) {
            return new Chat(
                    chat.getId(),
                    chat.getTitle(),
                    chat.getCreatedAt(),
                    chat.getUpdatedAt(),
                    messages.stream().map(Message::from).toList());
        }
    }

    public record Message(String role, String content, int sources, Instant createdAt) {

        static Message from(ConversationMessage message) {
            return new Message(
                    message.getRole(),
                    message.getContent(),
                    message.getSources() == null ? 0 : message.getSources().size(),
                    message.getCreatedAt());
        }
    }

    public record Feedback(
            UUID chatId, String rating, String comment, String question, Instant createdAt) {

        public static Feedback from(AnswerFeedback feedback) {
            return new Feedback(
                    feedback.getConversationId(),
                    feedback.getRating().name(),
                    feedback.getComment(),
                    feedback.getQuestion(),
                    feedback.getCreatedAt());
        }
    }

    public record Share(UUID chatId, String title, String audience, Instant createdAt) {

        public static Share from(SharedChat share) {
            return new Share(
                    share.getConversationId(),
                    share.getTitle(),
                    share.getAudience() == null ? null : share.getAudience().name(),
                    share.getCreatedAt());
        }
    }

    public record Watch(String question, String answer, Instant changedAt, Instant createdAt) {

        public static Watch from(AnswerWatch watch) {
            return new Watch(
                    watch.getQuestion(),
                    watch.getAnswer(),
                    watch.getChangedAt(),
                    watch.getCreatedAt());
        }
    }

    public record Usage(LocalDate day, int questions) {

        public static Usage from(DailyUsage usage) {
            return new Usage(usage.getKey().usageDay(), usage.getQuestions());
        }
    }
}
