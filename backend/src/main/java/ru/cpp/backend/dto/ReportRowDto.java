package ru.cpp.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Одна строка таблицы отчёта: одна закрытая партия. */
public record ReportRowDto(
        Integer batchId,
        String batchNumber,
        String houseName,
        String crossBreed,
        LocalDate plantingDate,
        LocalDate slaughterDate,
        LocalDate closedDate,
        int ageDays,                    // возраст при убое
        int initialCount,
        int actualCount,
        BigDecimal survivalPercent,
        BigDecimal avgDailyGainG,       // г/сут, может быть null
        BigDecimal fcr,                 // может быть null
        String fcrNote,                 // почему FCR пустой (иначе null)
        BigDecimal productYieldPercent
) {
}