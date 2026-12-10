package ru.cpp.backend.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Repository
public class IntegrationRepository {

    /** Краткие сведения о партии: достаточно id, номера и статуса. */
    public record BatchRef(int id, String number, String status) {}

    private final NamedParameterJdbcTemplate jdbc;

    public IntegrationRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Одним запросом находим все партии по списку номеров: номер -> BatchRef. */
    public Map<String, BatchRef> findBatches(Collection<String> numbers) {
        if (numbers.isEmpty()) {
            return Map.of();
        }
        return jdbc.query(
                        "SELECT batch_id, batch_number, status FROM batch WHERE batch_number IN (:numbers)",
                        Map.of("numbers", numbers), // Spring сам раскроет коллекцию в (?, ?, ?)
                        (rs, n) -> new BatchRef(
                                rs.getInt("batch_id"),
                                rs.getString("batch_number"),
                                rs.getString("status")))
                .stream()
                .collect(Collectors.toMap(BatchRef::number, Function.identity()));
    }

    /**
     * Вставка замера. Возвращает 1, если вставили, и 0, если такой замер уже есть.
     * ON CONFLICT ... DO NOTHING срабатывает на уникальном индексе uq_indicator_dedup.
     * Проверка и вставка происходят атомарно в СУБД, поэтому два одновременных запроса
     * не создадут дубль. Схема "SELECT, потом INSERT" так не умеет (гонка).
     */
    public int insertIndicator(int batchId, String type, BigDecimal value, String unit,
                               OffsetDateTime measuredAt, String sourceSystem) {
        String sql = """
                INSERT INTO indicator
                    (batch_id, indicator_type, value, unit, measured_at, received_at, source_system)
                VALUES
                    (:batchId, :type, :value, :unit, :measuredAt, now(), :source)
                ON CONFLICT (batch_id, indicator_type, measured_at, source_system) DO NOTHING
                """;
        return jdbc.update(sql, new MapSqlParameterSource()
                .addValue("batchId", batchId)
                .addValue("type", type)
                .addValue("value", value)
                .addValue("unit", unit)
                .addValue("measuredAt", Timestamp.from(measuredAt.toInstant()))
                .addValue("source", sourceSystem));
    }

    /**
     * Вставка или обновление инцидента (upsert, аналог Eloquent::upsert()).
     * Новый инцидент вставляется. Если инцидент с таким (source_system, external_id) уже есть,
     * он обновляется, но только если:
     *   1) он ещё не RESOLVED (решённый не "открываем" обратно) и
     *   2) что-то реально изменилось (иначе это дубль, и вернётся 0).
     * resolved_at ставится в now() при статусе RESOLVED, иначе остаётся NULL.
     * Возвращает 1 (вставлено или обновлено) или 0 (проигнорировано).
     */
    public int upsertIncident(int batchId, String externalId, String type, String description,
                              String status, OffsetDateTime occurredAt, String sourceSystem) {
        String sql = """
                INSERT INTO incident
                    (batch_id, external_id, incident_type, description, status,
                     occurred_at, resolved_at, received_at, source_system)
                VALUES
                    (:batchId, :externalId, :type, :description, :status,
                     :occurredAt,
                     CASE WHEN CAST(:status AS varchar) = 'RESOLVED' THEN now() END,
                     now(), :source)
                ON CONFLICT (source_system, external_id) DO UPDATE
                    SET status = EXCLUDED.status,
                        description = EXCLUDED.description,
                        resolved_at = CASE WHEN EXCLUDED.status = 'RESOLVED' THEN now() END
                    WHERE incident.status <> 'RESOLVED'
                      AND (incident.status <> EXCLUDED.status
                           OR incident.description IS DISTINCT FROM EXCLUDED.description)
                """;
        return jdbc.update(sql, new MapSqlParameterSource()
                .addValue("batchId", batchId)
                .addValue("externalId", externalId)
                .addValue("type", type)
                .addValue("description", description)
                .addValue("status", status)
                .addValue("occurredAt", Timestamp.from(occurredAt.toInstant()))
                .addValue("source", sourceSystem));
    }
}