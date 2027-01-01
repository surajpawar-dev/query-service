package com.suraj.groundly.query.usage;

import com.suraj.groundly.query.repository.DailyUsageRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Daily question counts in the database. These calls block, so {@link QuestionLimitService} runs
 * them off the event loop.
 */
@Service
@RequiredArgsConstructor
public class DailyUsageStore {

    /** Days of counts kept for each person; older ones are cleared as new days are counted. */
    static final int DAYS_KEPT = 31;

    private final DailyUsageRepository usage;

    /**
     * Counts a question for the day unless the limit is reached.
     *
     * @return whether the question was counted
     */
    @Transactional
    public boolean countQuestion(String ownerId, LocalDate day, int limit) {
        boolean counted = usage.countQuestion(ownerId, day, limit) == 1;
        if (counted) {
            usage.deleteBefore(ownerId, day.minusDays(DAYS_KEPT));
        }
        return counted;
    }

    @Transactional(readOnly = true)
    public int questionsOn(String ownerId, LocalDate day) {
        return usage.questionsOn(ownerId, day).orElse(0);
    }
}
