package com.suraj.rag.query.repository;

import com.suraj.rag.query.dto.FeedbackRating;
import com.suraj.rag.query.entity.AnswerFeedback;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnswerFeedbackRepository extends JpaRepository<AnswerFeedback, UUID> {

    Optional<AnswerFeedback> findByMessageId(UUID messageId);

    List<AnswerFeedback> findByMessageIdIn(Collection<UUID> messageIds);

    Page<AnswerFeedback> findByOwnerId(String ownerId, Pageable pageable);

    Page<AnswerFeedback> findByOwnerIdAndRating(
            String ownerId, FeedbackRating rating, Pageable pageable);
}
