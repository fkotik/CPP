-- Идентификатор инцидента в Ситуационном центре
-- (чтобы повторное сообщение обновляло статус, а не создавало дубль).
ALTER TABLE incident ADD COLUMN external_id VARCHAR(100);

-- Один и тот же инцидент СЦ не может появиться дважды.
-- В PostgreSQL NULL считаются «разными», поэтому демо-инциденты без external_id не мешают.
CREATE UNIQUE INDEX uq_incident_source_external
    ON incident (source_system, external_id);

-- Один замер = партия + тип показателя + момент измерения + источник.
-- Это защита от дублей на уровне СУБД: второй раз вставить нельзя.
CREATE UNIQUE INDEX uq_indicator_dedup
    ON indicator (batch_id, indicator_type, measured_at, source_system);