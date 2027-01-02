package com.suraj.groundly.query.slack;

import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;

/**
 * A finished answer for Slack.
 *
 * @param text the answer in Markdown, with its {@code [n]} citation marks
 * @param sources the passages it came from, numbered as the answer cites them
 * @param grounding how well the documents back it, when it was checked
 */
public record SlackAnswer(String text, List<SourceChunk> sources, Grounding grounding) {

    public SlackAnswer {
        sources = sources == null ? List.of() : List.copyOf(sources);
    }
}
