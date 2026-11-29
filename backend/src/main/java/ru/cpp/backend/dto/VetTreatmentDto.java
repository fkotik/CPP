package ru.cpp.backend.dto;

import ru.cpp.backend.entity.VetTreatment;

import java.time.Instant;
import java.time.LocalDate;

public record VetTreatmentDto(
        Integer id,
        LocalDate treatmentDate,
        String treatmentType,
        String treatmentTypeLabel,
        String drugName,
        String dosage,
        String method,
        String notes,
        String responsible,
        Instant createdAt
) {
    public static VetTreatmentDto from(VetTreatment t) {
        return new VetTreatmentDto(
                t.getId(),
                t.getTreatmentDate(),
                t.getTreatmentType().name(),
                t.getTreatmentType().getLabel(),
                t.getDrugName(),
                t.getDosage(),
                t.getMethod(),
                t.getNotes(),
                t.getResponsible().getFullName(),
                t.getCreatedAt());
    }
}