package com.suraj.groundly.query.conversation;

import com.suraj.groundly.query.dto.ConversationSearchHit;
import com.suraj.groundly.query.entity.Conversation;
import com.suraj.groundly.query.entity.ConversationMessage;
import com.suraj.groundly.query.repository.ConversationMessageRepository;
import com.suraj.groundly.query.repository.ConversationRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds the person's saved chats by words in their title or messages. Matching ignores case, and
 * the words are matched as typed, so {@code %} and {@code _} are not wildcards.
 */
@Service
@RequiredArgsConstructor
public class ConversationSearch {

    /** Characters shown on each side of the match in a snippet. */
    static final int SNIPPET_CONTEXT = 60;

    private static final char ESCAPE = '\\';
    private static final String WILDCARD = "%";
    private static final String ELLIPSIS = "...";

    /**
     * Heading, emphasis, code, quote and table marks, which read as noise in a one-line snippet.
     */
    private static final Pattern MARKDOWN_MARKS = Pattern.compile("[#*`>|]+");

    private final ConversationRepository conversations;
    private final ConversationMessageRepository messages;

    @Transactional(readOnly = true)
    public List<ConversationSearchHit> search(String ownerId, String query, int limit) {
        String words = normalise(query);
        if (words.isEmpty()) {
            return List.of();
        }
        String pattern = WILDCARD + escape(words.toLowerCase(Locale.ROOT)) + WILDCARD;
        List<Conversation> found = conversations.search(ownerId, pattern, PageRequest.of(0, limit));
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, ConversationMessage> newestMatch = new LinkedHashMap<>();
        for (ConversationMessage message :
                messages.findMatching(found.stream().map(Conversation::getId).toList(), pattern)) {
            newestMatch.putIfAbsent(message.getConversationId(), message);
        }
        return found.stream().map(chat -> hit(chat, newestMatch.get(chat.getId()), words)).toList();
    }

    private static ConversationSearchHit hit(
            Conversation chat, ConversationMessage match, String words) {
        String snippet = match == null ? null : snippet(match.getContent(), words);
        String role = match == null ? null : match.getRole();
        return new ConversationSearchHit(
                chat.getId(), chat.getTitle(), chat.getUpdatedAt(), snippet, role);
    }

    /** The text around the first match, on one line, with "..." where it was cut. */
    static String snippet(String content, String words) {
        String text = normalise(MARKDOWN_MARKS.matcher(content).replaceAll(" "));
        int at = text.toLowerCase(Locale.ROOT).indexOf(words.toLowerCase(Locale.ROOT));
        if (at < 0) {
            at = 0;
        }
        int start = Math.max(0, at - SNIPPET_CONTEXT);
        int end = Math.min(text.length(), at + words.length() + SNIPPET_CONTEXT);
        String cut = text.substring(start, end).strip();
        return (start > 0 ? ELLIPSIS : "") + cut + (end < text.length() ? ELLIPSIS : "");
    }

    /** Collapses runs of spaces and line breaks, so "due date" finds "due date". */
    static String normalise(String text) {
        return text == null ? "" : text.strip().replaceAll("\\s+", " ");
    }

    /** Makes {@code %}, {@code _} and the escape character match themselves. */
    static String escape(String words) {
        StringBuilder escaped = new StringBuilder(words.length());
        for (char c : words.toCharArray()) {
            if (c == '%' || c == '_' || c == ESCAPE) {
                escaped.append(ESCAPE);
            }
            escaped.append(c);
        }
        return escaped.toString();
    }
}
