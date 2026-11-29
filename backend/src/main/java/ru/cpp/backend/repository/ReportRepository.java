package ru.cpp.backend.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

@Repository
public class ReportRepository {

    /** "Сырая" строка из БД: формулы привеса и FCR считаются уже в сервисе, на Java. */
    public record RawRow(
            int batchId, String batchNumber, String houseName, String crossBreed,
            LocalDate plantingDate, LocalDate slaughterDate, Instant closedAt,
            int initialCount, int actualCount,
            BigDecimal finalLiveWeight,      // кг
            BigDecimal survivalPercent, BigDecimal yieldPercent,
            BigDecimal dayOldWeight,         // г, null если нет нормы для кросса
            BigDecimal feedKg,               // сумма корма в кг по известным единицам, null если нет данных
            int feedRecords,                 // сколько всего показателей корма
            int unknownUnitRecords) {        // из них с неизвестной единицей
    }

    // LEFT JOIN LATERAL: подзапрос, который может ссылаться на b (текущую партию).
    // Он считает сумму корма ПО ОДНОЙ партии и возвращает ровно одну строку,
    // поэтому строки партий не размножаются. Единицы: кг, т, г (латиница и кириллица).
    private static final String CLOSED_BATCHES = """
            SELECT b.batch_id, b.batch_number, h.house_name, b.cross_breed,
                   b.planting_date, s.slaughter_date, b.closed_at,
                   b.initial_count, s.actual_count, s.final_live_weight,
                   s.survival_rate_percent, s.product_yield_percent,
                   gn.avg_weight_g AS day_old_weight,
                   f.feed_kg, f.feed_records, f.unknown_units
            FROM batch b
            JOIN poultry_house h   ON h.house_id = b.house_id
            JOIN slaughter_result s ON s.batch_id = b.batch_id
            LEFT JOIN growth_norm gn ON gn.cross_breed = b.cross_breed AND gn.age_days = 0
            LEFT JOIN LATERAL (
                SELECT SUM(CASE
                               WHEN lower(i.unit) IN ('kg', 'кг') THEN i.value
                               WHEN lower(i.unit) IN ('t', 'т')   THEN i.value * 1000
                               WHEN lower(i.unit) IN ('g', 'г')   THEN i.value / 1000
                           END) AS feed_kg,
                       COUNT(*) AS feed_records,
                       COUNT(*) FILTER (WHERE lower(i.unit) NOT IN ('kg','кг','t','т','g','г')) AS unknown_units
                FROM indicator i
                WHERE i.batch_id = b.batch_id AND i.indicator_type = 'FEED_CONSUMPTION'
            ) f ON TRUE
            WHERE b.status = 'CLOSED'
              AND b.closed_at >= :periodStart
              AND b.closed_at <  :periodEnd
            ORDER BY b.closed_at, b.batch_id
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public ReportRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Период задаётся как [start; end): конец НЕ включается (это начало следующего дня). */
    public List<RawRow> findClosedBatches(OffsetDateTime periodStart, OffsetDateTime periodEnd) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("periodStart", periodStart)
                .addValue("periodEnd", periodEnd);

        return jdbc.query(CLOSED_BATCHES, params, (rs, rowNum) -> new RawRow(
                rs.getInt("batch_id"),
                rs.getString("batch_number"),
                rs.getString("house_name"),
                rs.getString("cross_breed"),
                rs.getObject("planting_date", LocalDate.class),
                rs.getObject("slaughter_date", LocalDate.class),
                rs.getObject("closed_at", OffsetDateTime.class).toInstant(),
                rs.getInt("initial_count"),
                rs.getInt("actual_count"),
                rs.getBigDecimal("final_live_weight"),
                rs.getBigDecimal("survival_rate_percent"),
                rs.getBigDecimal("product_yield_percent"),
                rs.getBigDecimal("day_old_weight"),   // у LEFT JOIN может быть NULL -> вернётся null
                rs.getBigDecimal("feed_kg"),          // SUM без строк = NULL -> null
                rs.getInt("feed_records"),
                rs.getInt("unknown_units")));
    }
}