package com.suraj.groundly.query.repository;

import com.suraj.groundly.query.entity.SavedAnswer;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SavedAnswerRepository extends JpaRepository<SavedAnswer, UUID> {

    Optional<SavedAnswer> findByOwnerIdAndCacheKey(String ownerId, String cacheKey);

    @Modifying
    @Query("delete from SavedAnswer a where a.ownerId = :ownerId and a.expiresAt <= :now")
    int deleteExpired(@Param("ownerId") String ownerId, @Param("now") Instant now);

    @Modifying
    @Query("delete from SavedAnswer x where x.ownerId = :ownerId")
    int deleteAllOwnedBy(@Param("ownerId") String ownerId);

    @Modifying
    @Query(
            "delete from SavedAnswer a where a.ownerId = :ownerId"
                    + " and a.questionHash = :questionHash")
    int deleteByQuestion(
            @Param("ownerId") String ownerId, @Param("questionHash") String questionHash);

    /** The person's saved answers still in use whose sources include the document. */
    @Query(
            value =
                    "select * from saved_answers where owner_id = :ownerId"
                            + " and expires_at > :now and sources @> cast(:probe as jsonb)"
                            + " order by created_at desc limit :limit",
            nativeQuery = true)
    List<SavedAnswer> findCiting(
            @Param("ownerId") String ownerId,
            @Param("probe") String probe,
            @Param("now") Instant now,
            @Param("limit") int limit);

    @Modifying
    @Query(
            value =
                    "delete from saved_answers where owner_id = :ownerId"
                            + " and sources @> cast(:probe as jsonb)",
            nativeQuery = true)
    int deleteCiting(@Param("ownerId") String ownerId, @Param("probe") String probe);
}
