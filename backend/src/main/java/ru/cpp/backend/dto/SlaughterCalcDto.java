package ru.cpp.backend.dto;

import java.math.BigDecimal;

/** Результат расчёта: и для предпросмотра, и при сохранении. */
public record SlaughterCalcDto(
        BigDecimal productYieldPercent,
        BigDecimal survivalRatePercent,
        int lostCount                    // initial_count - actual_count (падёж и выбраковка)
) {
}