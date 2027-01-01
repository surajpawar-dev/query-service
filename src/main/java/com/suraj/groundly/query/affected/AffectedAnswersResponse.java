package com.suraj.groundly.query.affected;

import java.util.List;

/**
 * The answers that used a replaced document, those that used a changed part first.
 *
 * @param affected how many used a part that changed
 * @param unaffected how many used only parts that did not change
 */
public record AffectedAnswersResponse(List<AffectedAnswer> answers, int affected, int unaffected) {

    static AffectedAnswersResponse of(List<AffectedAnswer> answers) {
        int affected = (int) answers.stream().filter(AffectedAnswer::usedChangedPart).count();
        return new AffectedAnswersResponse(answers, affected, answers.size() - affected);
    }
}
