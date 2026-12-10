package ru.cpp.backend.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** Один замер от Ситуационного центра. */
public record IndicatorItem(
        String batchNumber,        // номер партии, например "Б-2025-010"
        String indicatorType,      // код: TEMPERATURE, HUMIDITY, FEED_CONSUMPTION ...
        BigDecimal value,          // значение
        String unit,               // единица: °C, %, kg ... (обязательна, до 20 символов)
        OffsetDateTime measuredAt  // момент измерения (ISO-8601 со смещением)
) {}