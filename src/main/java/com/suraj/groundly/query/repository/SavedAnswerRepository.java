package com.suraj.groundly.query.repository;

import com.suraj.groundly.query.entity.SavedAnswer;
import java.time.Instant;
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
    @Query(
            "delete from SavedAnswer a where a.ownerId = :ownerId"
                    + " and a.questionHash = :questionHash")
    int deleteByQuestion(
            @Param("ownerId") String ownerId, @Param("questionHash") String questionHash);
}
