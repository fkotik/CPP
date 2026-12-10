package ru.cpp.backend.dto;

import java.time.OffsetDateTime;

/** Один инцидент от Ситуационного центра. */
public record IncidentItem(
        String externalId,         // ID инцидента в СЦ (по нему ищем дубль/обновление)
        String batchNumber,
        String incidentType,       // код, например TEMPERATURE_HIGH
        String description,
        String status,             // OPEN / IN_PROGRESS / RESOLVED (если не указан, считаем OPEN)
        OffsetDateTime occurredAt  // когда случился
) {}