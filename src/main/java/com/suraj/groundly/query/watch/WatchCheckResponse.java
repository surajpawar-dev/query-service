package com.suraj.groundly.query.watch;

import java.util.List;

/**
 * The person's watched questions after a check.
 *
 * @param checked how many were looked at again in this check
 * @param changed how many have a change the person has not seen
 */
public record WatchCheckResponse(List<WatchView> watches, int checked, int changed) {

    static WatchCheckResponse of(List<WatchView> watches, int checked) {
        return new WatchCheckResponse(
                watches, checked, (int) watches.stream().filter(WatchView::changed).count());
    }
}
