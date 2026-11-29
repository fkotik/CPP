package ru.cpp.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Весь отчёт: период, карточки (средние) и строки таблицы. Средние = null, если нечего усреднять. */
public record ReportDto(
        LocalDate from,
        LocalDate to,
        int batchCount,
        BigDecimal avgSurvivalPercent,
        BigDecimal avgDailyGainG,
        BigDecimal avgFcr,
        BigDecimal avgYieldPercent,
        List<ReportRowDto> rows
) {
}