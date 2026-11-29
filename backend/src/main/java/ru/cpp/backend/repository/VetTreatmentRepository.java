package ru.cpp.backend.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.cpp.backend.entity.VetTreatment;

import java.util.List;

public interface VetTreatmentRepository extends JpaRepository<VetTreatment, Integer> {

    // Сначала новые (как договорились). Ответственный подтягивается тем же запросом.
    @EntityGraph(attributePaths = "responsible")
    List<VetTreatment> findByBatch_IdOrderByTreatmentDateDescIdDesc(Integer batchId);
}