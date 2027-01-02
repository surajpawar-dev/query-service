package com.suraj.groundly.query.repository;

import com.suraj.groundly.query.dto.FeedbackRating;
import com.suraj.groundly.query.entity.AnswerFeedback;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AnswerFeedbackRepository extends JpaRepository<AnswerFeedback, UUID> {

    Optional<AnswerFeedback> findByMessageId(UUID messageId);

    List<AnswerFeedback> findByMessageIdIn(Collection<UUID> messageIds);

    Page<AnswerFeedback> findByOwnerId(String ownerId, Pageable pageable);

    List<AnswerFeedback> findAllByOwnerIdOrderByCreatedAtAsc(String ownerId);

    @Modifying
    @Query("delete from AnswerFeedback x where x.ownerId = :ownerId")
    int deleteAllOwnedBy(@Param("ownerId") String ownerId);

    Page<AnswerFeedback> findByOwnerIdAndRating(
            String ownerId, FeedbackRating rating, Pageable pageable);
}
