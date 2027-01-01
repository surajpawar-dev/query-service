package com.suraj.groundly.query.watch;

import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;

/** An answer written for a watched question, with what it came from. */
record WatchedAnswer(String answer, List<SourceChunk> sources, Grounding grounding) {}
