package com.suraj.groundly.query.repository;

import com.suraj.groundly.query.entity.AnswerWatch;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AnswerWatchRepository extends JpaRepository<AnswerWatch, UUID> {

    List<AnswerWatch> findByOwnerIdOrderByCreatedAtDesc(String ownerId);

    @Modifying
    @Query("delete from AnswerWatch x where x.ownerId = :ownerId")
    int deleteAllOwnedBy(@Param("ownerId") String ownerId);

    Optional<AnswerWatch> findByIdAndOwnerId(UUID id, String ownerId);

    long countByOwnerId(String ownerId);
}
