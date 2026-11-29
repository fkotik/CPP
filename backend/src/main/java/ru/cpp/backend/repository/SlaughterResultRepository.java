package ru.cpp.backend.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.cpp.backend.entity.SlaughterResult;

import java.util.Optional;

public interface SlaughterResultRepository extends JpaRepository<SlaughterResult, Integer> {

    // SELECT count(*) > 0 ... WHERE batch_id = ?
    boolean existsByBatch_Id(Integer batchId);

    // Optional: результата может не быть
    @EntityGraph(attributePaths = "responsible")
    Optional<SlaughterResult> findByBatch_Id(Integer batchId);
}