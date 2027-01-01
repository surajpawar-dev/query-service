package com.suraj.groundly.query.service;

import com.suraj.groundly.query.dto.SourceChunk;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gives each source the number an answer cites it by, such as {@code [2]}. Passages from the same
 * page of the same file share one number, so a page found twice is cited once.
 */
public final class Citations {

    /** The metadata key that holds a source's citation number. */
    public static final String CITATION = "citation";

    static final String PAGE_NUMBER = "pageNumber";
    static final String SOURCE_PATH = "source";

    private Citations() {}

    /** The sources in the same order, each with its citation number in its metadata. */
    public static List<SourceChunk> number(List<SourceChunk> sources) {
        Map<String, Integer> numbers = new HashMap<>();
        List<SourceChunk> numbered = new ArrayList<>(sources.size());
        for (SourceChunk source : sources) {
            int citation = numbers.computeIfAbsent(placeOf(source), place -> numbers.size() + 1);
            Map<String, Object> metadata =
                    source.metadata() == null
                            ? new LinkedHashMap<>()
                            : new LinkedHashMap<>(source.metadata());
            metadata.put(CITATION, citation);
            numbered.add(
                    new SourceChunk(
                            source.documentId(),
                            source.chunkId(),
                            source.chunkOrder(),
                            source.content(),
                            source.score(),
                            metadata));
        }
        return numbered;
    }

    /** Numbered sources grouped by citation, in citation order. */
    public static Map<Integer, List<SourceChunk>> byCitation(List<SourceChunk> numbered) {
        Map<Integer, List<SourceChunk>> groups = new LinkedHashMap<>();
        for (SourceChunk source : numbered) {
            groups.computeIfAbsent(citationOf(source), key -> new ArrayList<>()).add(source);
        }
        return groups;
    }

    static int citationOf(SourceChunk source) {
        Object value = source.metadata() == null ? null : source.metadata().get(CITATION);
        return value instanceof Number number ? number.intValue() : 0;
    }

    public static Object pageOf(SourceChunk source) {
        return source.metadata() == null ? null : source.metadata().get(PAGE_NUMBER);
    }

    /** The file name from a source's storage path, such as {@code id/report.pdf}. */
    public static String fileNameOf(SourceChunk source) {
        Object path = source.metadata() == null ? null : source.metadata().get(SOURCE_PATH);
        if (path instanceof String text && !text.isBlank()) {
            return text.substring(text.lastIndexOf('/') + 1);
        }
        return "document " + source.documentId();
    }

    /** The same page of the same file, or the passage itself when the file has no pages. */
    private static String placeOf(SourceChunk source) {
        Object page = pageOf(source);
        return page == null
                ? source.documentId() + "/part/" + source.chunkId()
                : source.documentId() + "/page/" + page;
    }
}
