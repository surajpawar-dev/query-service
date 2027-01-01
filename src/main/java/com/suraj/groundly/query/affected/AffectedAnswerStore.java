package com.suraj.groundly.query.affected;

import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.Conversation;
import com.suraj.groundly.query.entity.ConversationMessage;
import com.suraj.groundly.query.entity.SavedAnswer;
import com.suraj.groundly.query.repository.ConversationMessageRepository;
import com.suraj.groundly.query.repository.ConversationRepository;
import com.suraj.groundly.query.repository.SavedAnswerRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Finds the person's answers whose sources came from a document, in chats and saved answers. */
@Component
public class AffectedAnswerStore {

    /** The most answers of each kind one look returns. */
    static final int MAX_ANSWERS = 50;

    /** Characters of an answer shown. */
    static final int ANSWER_PREVIEW = 220;

    /** Words a changed sentence must share with the question and answer to count as used. */
    static final int MIN_SHARED_WORDS = 2;

    /**
     * Share of a passage one sentence must fill for the passage to count as that sentence alone.
     */
    static final double WHOLE_PASSAGE = 0.6;

    /** Letters compared per word, so "remote" and "remotely" match. */
    private static final int STEM = 5;

    private static final int MIN_WORD = 3;
    private static final Set<String> COMMON_WORDS =
            Set.of(
                    "the", "and", "for", "are", "was", "were", "with", "that", "this", "from",
                    "have", "has", "had", "not", "but", "can", "may", "must", "will", "what",
                    "when", "how", "does", "did", "you", "your", "our", "its", "per", "all", "any",
                    "yes", "there", "their", "they", "into", "about", "which", "who");
    private static final Pattern WORDS = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final String PROBE = "[{\"documentId\":\"%s\"}]";
    private static final String ELLIPSIS = "...";
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern END_MARKS = Pattern.compile("[.!?।:;,]+$");
    private static final Pattern MARKDOWN_MARKS = Pattern.compile("[#*`>|]+");

    private final ConversationMessageRepository messages;
    private final ConversationRepository conversations;
    private final SavedAnswerRepository savedAnswers;
    private final Clock clock;

    public AffectedAnswerStore(
            ConversationMessageRepository messages,
            ConversationRepository conversations,
            SavedAnswerRepository savedAnswers,
            Clock clock) {
        this.messages = messages;
        this.conversations = conversations;
        this.savedAnswers = savedAnswers;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<AffectedAnswer> find(String ownerId, AffectedAnswersRequest request) {
        String probe = PROBE.formatted(request.documentId());
        List<String> changed =
                request.changedSentences().stream()
                        .map(AffectedAnswerStore::flat)
                        .filter(s -> !s.isEmpty())
                        .toList();
        List<AffectedAnswer> found = new ArrayList<>();
        List<ConversationMessage> answers = messages.findAnswersCiting(ownerId, probe, MAX_ANSWERS);
        Map<UUID, Conversation> chats =
                conversations
                        .findAllById(
                                answers.stream()
                                        .map(ConversationMessage::getConversationId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(Collectors.toMap(Conversation::getId, Function.identity()));
        for (ConversationMessage answer : answers) {
            String question =
                    messages.findByConversationIdAndPosition(
                                    answer.getConversationId(), answer.getPosition() - 1)
                            .map(ConversationMessage::getContent)
                            .orElse(null);
            Conversation chat = chats.get(answer.getConversationId());
            String hit =
                    changedPart(
                            answer.getSources(),
                            request.documentId(),
                            changed,
                            request.changedSentences(),
                            question + " " + answer.getContent());
            found.add(
                    new AffectedAnswer(
                            AffectedAnswer.CHAT,
                            answer.getConversationId(),
                            answer.getId(),
                            chat == null ? null : chat.getTitle(),
                            question,
                            preview(answer.getContent()),
                            answer.getCreatedAt(),
                            changed.isEmpty() || hit != null,
                            hit));
        }
        for (SavedAnswer saved :
                newestPerQuestion(
                        savedAnswers.findCiting(ownerId, probe, clock.instant(), MAX_ANSWERS))) {
            String hit =
                    changedPart(
                            saved.getSources(),
                            request.documentId(),
                            changed,
                            request.changedSentences(),
                            saved.getQuestion() + " " + saved.getAnswer());
            found.add(
                    new AffectedAnswer(
                            AffectedAnswer.SAVED,
                            null,
                            null,
                            null,
                            saved.getQuestion(),
                            preview(saved.getAnswer()),
                            saved.getCreatedAt(),
                            changed.isEmpty() || hit != null,
                            hit));
        }
        found.sort(
                Comparator.comparing(AffectedAnswer::usedChangedPart)
                        .reversed()
                        .thenComparing(AffectedAnswer::answeredAt, Comparator.reverseOrder()));
        return found;
    }

    /** Forgets the person's saved answers built from the document, so it is asked afresh. */
    @Transactional
    public int forget(String ownerId, UUID documentId) {
        return savedAnswers.deleteCiting(ownerId, PROBE.formatted(documentId));
    }

    /**
     * The changed sentence the answer relied on: it sits in a passage the answer used from the
     * document, and either fills that passage or shares words with the question and answer. A
     * passage that only holds a changed sentence next to the one the answer needed doesn't count.
     */
    static String changedPart(
            List<SourceChunk> sources,
            UUID documentId,
            List<String> flatChanged,
            List<String> changed,
            String asked) {
        if (sources == null || flatChanged.isEmpty()) {
            return null;
        }
        Set<String> askedWords = words(asked == null ? "" : asked);
        String best = null;
        int bestShared = MIN_SHARED_WORDS - 1;
        for (SourceChunk source : sources) {
            if (!documentId.equals(source.documentId()) || source.content() == null) {
                continue;
            }
            String passage = flat(source.content());
            for (String sentence : flatChanged) {
                if (!passage.contains(sentence)) {
                    continue;
                }
                if (sentence.length() >= passage.length() * WHOLE_PASSAGE) {
                    return originalOf(changed, sentence);
                }
                int shared = shared(words(sentence), askedWords);
                if (shared > bestShared) {
                    bestShared = shared;
                    best = sentence;
                }
            }
        }
        return best == null ? null : originalOf(changed, best);
    }

    /** Content words, cut to their first letters so word endings don't matter. */
    static Set<String> words(String text) {
        Set<String> found = new HashSet<>();
        var matcher = WORDS.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String word = matcher.group();
            if (word.length() >= MIN_WORD && !COMMON_WORDS.contains(word)) {
                found.add(word.length() > STEM ? word.substring(0, STEM) : word);
            }
        }
        return found;
    }

    private static int shared(Set<String> one, Set<String> other) {
        int count = 0;
        for (String word : one) {
            if (other.contains(word)) {
                count++;
            }
        }
        return count;
    }

    /** One saved answer per question, the newest, as the same question can be kept twice. */
    private static List<SavedAnswer> newestPerQuestion(List<SavedAnswer> saved) {
        Map<String, SavedAnswer> newest = new LinkedHashMap<>();
        for (SavedAnswer answer : saved) {
            newest.merge(
                    flat(answer.getQuestion() == null ? "" : answer.getQuestion()),
                    answer,
                    (kept, other) ->
                            other.getCreatedAt().isAfter(kept.getCreatedAt()) ? other : kept);
        }
        return List.copyOf(newest.values());
    }

    private static String originalOf(List<String> changed, String flatSentence) {
        return changed.stream()
                .filter(s -> flat(s).equals(flatSentence))
                .findFirst()
                .orElse(flatSentence);
    }

    /** Lower case, one space between words, no closing punctuation: how sentences are compared. */
    static String flat(String text) {
        String flat = SPACES.matcher(text.strip().toLowerCase(Locale.ROOT)).replaceAll(" ");
        return END_MARKS.matcher(flat).replaceAll("");
    }

    static String preview(String answer) {
        if (answer == null) {
            return null;
        }
        String text =
                SPACES.matcher(MARKDOWN_MARKS.matcher(answer).replaceAll(" "))
                        .replaceAll(" ")
                        .strip();
        return text.length() <= ANSWER_PREVIEW
                ? text
                : text.substring(0, ANSWER_PREVIEW).strip() + ELLIPSIS;
    }
}
