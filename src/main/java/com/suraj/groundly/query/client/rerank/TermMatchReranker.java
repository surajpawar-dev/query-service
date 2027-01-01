package com.suraj.groundly.query.client.rerank;

import com.suraj.groundly.query.dto.SourceChunk;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * A reranker that needs no model server. It scores each found chunk by how many of the question's
 * words it contains, how many of the question's word pairs it contains side by side, and where the
 * search ranked it, then keeps the best {@code topK}. It is the default second pass; a
 * cross-encoder ({@link TeiReranker}) ranks better when one can be run.
 */
@Component
@ConditionalOnProperty(prefix = "app.retrieval.reranker", name = "provider", havingValue = "local")
public class TermMatchReranker implements Reranker {

    static final double WORD_WEIGHT = 0.55;
    static final double PAIR_WEIGHT = 0.15;
    static final double SEARCH_RANK_WEIGHT = 0.30;

    private static final Pattern NOT_A_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final int SHORTEST_WORD = 2;
    private static final int SHORTEST_STEM = 3;

    /** Common words that say nothing about which chunk answers the question. */
    private static final Set<String> COMMON_WORDS =
            Set.of(
                    "a", "an", "and", "are", "as", "at", "be", "by", "can", "do", "does", "for",
                    "from", "how", "i", "if", "in", "is", "it", "me", "my", "of", "on", "or", "our",
                    "should", "that", "the", "their", "there", "this", "to", "was", "we", "what",
                    "when", "where", "which", "who", "why", "will", "with", "you", "your");

    @Override
    public Mono<List<SourceChunk>> rerank(String question, List<SourceChunk> candidates, int topK) {
        List<String> questionWords = words(question);
        if (questionWords.isEmpty() || candidates.size() <= 1) {
            return Mono.just(firstOf(candidates, topK));
        }
        Set<String> wanted = new HashSet<>(questionWords);
        Set<String> wantedPairs = pairs(questionWords);
        List<Scored> scored = new ArrayList<>(candidates.size());
        for (int rank = 0; rank < candidates.size(); rank++) {
            SourceChunk chunk = candidates.get(rank);
            List<String> chunkWords = words(chunk.content());
            double wordShare = share(wanted, new HashSet<>(chunkWords));
            double pairShare = wantedPairs.isEmpty() ? 0 : share(wantedPairs, pairs(chunkWords));
            double searchRank = 1.0 - (double) rank / candidates.size();
            double score =
                    WORD_WEIGHT * wordShare
                            + PAIR_WEIGHT * pairShare
                            + SEARCH_RANK_WEIGHT * searchRank;
            scored.add(new Scored(chunk, score, rank));
        }
        scored.sort(
                Comparator.comparingDouble(Scored::score)
                        .reversed()
                        .thenComparingInt(Scored::rank));
        return Mono.just(
                scored.stream().limit(topK).map(TermMatchReranker::withRerankScore).toList());
    }

    /** Lower-case words of a text, without common words, each cut to a simple stem. */
    static List<String> words(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<String> words = new ArrayList<>();
        for (String word : NOT_A_WORD.split(text.toLowerCase(Locale.ROOT))) {
            if (word.length() >= SHORTEST_WORD && !COMMON_WORDS.contains(word)) {
                words.add(stem(word));
            }
        }
        return words;
    }

    /**
     * Drops a plural, a verb ending and a final "e", so "expense" and "expenses" match, and so do
     * "approve", "approved" and "approving".
     */
    static String stem(String word) {
        String stem = word;
        if (stem.endsWith("s") && !stem.endsWith("ss")) {
            stem = cut(stem, 1);
        }
        if (stem.endsWith("ing")) {
            stem = cut(stem, 3);
        } else if (stem.endsWith("ed")) {
            stem = cut(stem, 2);
        }
        if (stem.endsWith("e")) {
            stem = cut(stem, 1);
        }
        return stem;
    }

    /** The word without its last letters, unless that would leave too short a stem. */
    private static String cut(String word, int letters) {
        return word.length() - letters >= SHORTEST_STEM
                ? word.substring(0, word.length() - letters)
                : word;
    }

    private static Set<String> pairs(List<String> words) {
        Set<String> pairs = new HashSet<>();
        for (int i = 1; i < words.size(); i++) {
            pairs.add(words.get(i - 1) + ' ' + words.get(i));
        }
        return pairs;
    }

    private static double share(Set<String> wanted, Set<String> found) {
        int matched = 0;
        for (String item : wanted) {
            if (found.contains(item)) {
                matched++;
            }
        }
        return (double) matched / wanted.size();
    }

    private static List<SourceChunk> firstOf(List<SourceChunk> candidates, int topK) {
        return candidates.size() > topK ? candidates.subList(0, topK) : candidates;
    }

    /** The chunk with its new score, and the search score kept beside it. */
    private static SourceChunk withRerankScore(Scored scored) {
        SourceChunk chunk = scored.chunk();
        Map<String, Object> metadata =
                chunk.metadata() == null
                        ? new LinkedHashMap<>()
                        : new LinkedHashMap<>(chunk.metadata());
        metadata.put(TeiReranker.RETRIEVAL_SCORE_KEY, chunk.score());
        return new SourceChunk(
                chunk.documentId(),
                chunk.chunkId(),
                chunk.chunkOrder(),
                chunk.content(),
                scored.score(),
                metadata);
    }

    private record Scored(SourceChunk chunk, double score, int rank) {}
}
