package com.suraj.groundly.query.repository;

import com.suraj.groundly.query.entity.DailyUsage;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyUsageRepository extends JpaRepository<DailyUsage, DailyUsage.Key> {

    /**
     * Counts one more question for the day, in one statement so two questions at the same moment
     * are both counted. Nothing is counted once the day's limit is reached.
     *
     * @return 1 when the question was counted, 0 when the limit was already reached
     */
    @Modifying
    @Query(
            value =
                    "insert into daily_usage (owner_id, usage_day, questions)"
                            + " values (:ownerId, :day, 1)"
                            + " on conflict (owner_id, usage_day) do update"
                            + " set questions = daily_usage.questions + 1"
                            + " where daily_usage.questions < :limit",
            nativeQuery = true)
    int countQuestion(
            @Param("ownerId") String ownerId,
            @Param("day") LocalDate day,
            @Param("limit") int limit);

    @Query(
            "select u.questions from DailyUsage u"
                    + " where u.key.ownerId = :ownerId and u.key.usageDay = :day")
    Optional<Integer> questionsOn(@Param("ownerId") String ownerId, @Param("day") LocalDate day);

    @Modifying
    @Query("delete from DailyUsage u where u.key.ownerId = :ownerId and u.key.usageDay < :before")
    int deleteBefore(@Param("ownerId") String ownerId, @Param("before") LocalDate before);

    @Query("select u from DailyUsage u where u.key.ownerId = :ownerId order by u.key.usageDay")
    List<DailyUsage> findAllOwnedBy(@Param("ownerId") String ownerId);

    @Modifying
    @Query("delete from DailyUsage u where u.key.ownerId = :ownerId")
    int deleteAllOwnedBy(@Param("ownerId") String ownerId);
}
