package com.suraj.groundly.query.repository;

import com.suraj.groundly.query.entity.AnswerWatch;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnswerWatchRepository extends JpaRepository<AnswerWatch, UUID> {

    List<AnswerWatch> findByOwnerIdOrderByCreatedAtDesc(String ownerId);

    Optional<AnswerWatch> findByIdAndOwnerId(UUID id, String ownerId);

    long countByOwnerId(String ownerId);
}
