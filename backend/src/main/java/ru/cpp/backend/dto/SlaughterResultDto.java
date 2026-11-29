package ru.cpp.backend.dto;

import ru.cpp.backend.entity.SlaughterResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record SlaughterResultDto(
        Integer id,
        LocalDate slaughterDate,
        int actualCount,
        BigDecimal finalLiveWeight,       // кг
        BigDecimal productOutputWeight,   // кг
        BigDecimal productYieldPercent,
        BigDecimal survivalRatePercent,
        String qualityResult,
        String qualityResultLabel,
        Integer defectCount,              // может быть null
        String responsible,
        Instant createdAt
) {
    public static SlaughterResultDto from(SlaughterResult r) {
        return new SlaughterResultDto(
                r.getId(),
                r.getSlaughterDate(),
                r.getActualCount(),
                r.getFinalLiveWeight(),
                r.getProductOutputWeight(),
                r.getProductYieldPercent(),
                r.getSurvivalRatePercent(),
                r.getQualityResult().name(),
                r.getQualityResult().getLabel(),
                r.getDefectCount(),
                r.getResponsible().getFullName(),
                r.getCreatedAt());
    }
}