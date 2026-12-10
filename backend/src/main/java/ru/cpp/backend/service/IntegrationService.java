package ru.cpp.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.cpp.backend.dto.*;
import ru.cpp.backend.dto.IntegrationResult.Rejection;
import ru.cpp.backend.exception.ApiException;
import ru.cpp.backend.repository.IntegrationRepository;
import ru.cpp.backend.repository.IntegrationRepository.BatchRef;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class IntegrationService {

    private static final int MAX_ITEMS = 1000;
    // Код типа: латиница в верхнем регистре, цифры и "_", 2-50 символов
    // (indicator_type в БД до 50 символов).
    private static final Pattern TYPE_CODE = Pattern.compile("^[A-Z][A-Z0-9_]{1,49}$");
    // value в БД numeric(14,4): до 10 цифр до запятой.
    private static final BigDecimal MAX_ABS_VALUE = new BigDecimal("1000000000");
    private static final Set<String> INCIDENT_STATUSES = Set.of("OPEN", "IN_PROGRESS", "RESOLVED");

    private final IntegrationRepository repository;
    private final String sourceSystem;

    public IntegrationService(IntegrationRepository repository,
                              @Value("${app.integration.source-system}") String sourceSystem) {
        this.repository = repository;
        this.sourceSystem = sourceSystem;
    }

    // ---------- Показатели ----------

    /**
     * Одна транзакция на всю пачку. Ошибки валидации записей её не откатывают,
     * потому что плохие записи мы просто не пытаемся вставлять.
     */
    @Transactional
    public IntegrationResult saveIndicators(List<IndicatorItem> items) {
        checkSize(items);
        Map<String, BatchRef> batches = repository.findBatches(
                numbersOf(items.stream().map(i -> i == null ? null : i.batchNumber())));

        List<Rejection> rejected = new ArrayList<>();
        int saved = 0;
        int duplicates = 0;

        for (int i = 0; i < items.size(); i++) {
            IndicatorItem item = items.get(i);
            String error = validateIndicator(item, batches);
            if (error != null) {
                rejected.add(new Rejection(i, error));
                continue;
            }
            BatchRef batch = batches.get(item.batchNumber().trim());
            int rows = repository.insertIndicator(batch.id(), item.indicatorType(), item.value(),
                    item.unit().trim(), item.measuredAt(), sourceSystem);
            if (rows == 1) {
                saved++;
            } else {
                duplicates++;
            }
        }
        return new IntegrationResult(items.size(), saved, duplicates, rejected);
    }

    /** Возвращает текст ошибки или null, если запись корректна. */
    private String validateIndicator(IndicatorItem item, Map<String, BatchRef> batches) {
        if (item == null) return "Пустой элемент";
        if (isBlank(item.batchNumber())) return "Не указан batchNumber";
        if (item.indicatorType() == null || !TYPE_CODE.matcher(item.indicatorType()).matches()) {
            return "indicatorType должен быть кодом вида TEMPERATURE (A-Z, 0-9, _)";
        }
        if (item.value() == null) return "Не указано value";
        if (item.value().abs().compareTo(MAX_ABS_VALUE) >= 0) return "Слишком большое значение value";
        if (isBlank(item.unit())) return "Не указано unit";
        if (item.unit().trim().length() > 20) return "unit длиннее 20 символов";
        if (item.measuredAt() == null) return "Не указано measuredAt";
        if (item.measuredAt().isAfter(OffsetDateTime.now().plusMinutes(5))) {
            return "measuredAt в будущем";
        }
        BatchRef batch = batches.get(item.batchNumber().trim());
        if (batch == null) return "Партия не найдена: " + item.batchNumber();
        if ("CLOSED".equals(batch.status())) return "Партия закрыта, показатели не принимаются";
        return null;
    }

    // ---------- Инциденты ----------

    @Transactional
    public IntegrationResult saveIncidents(List<IncidentItem> items) {
        checkSize(items);
        Map<String, BatchRef> batches = repository.findBatches(
                numbersOf(items.stream().map(i -> i == null ? null : i.batchNumber())));

        List<Rejection> rejected = new ArrayList<>();
        int saved = 0;
        int duplicates = 0;

        for (int i = 0; i < items.size(); i++) {
            IncidentItem item = items.get(i);
            String error = validateIncident(item, batches);
            if (error != null) {
                rejected.add(new Rejection(i, error));
                continue;
            }
            BatchRef batch = batches.get(item.batchNumber().trim());
            String status = isBlank(item.status()) ? "OPEN" : item.status();
            int rows = repository.upsertIncident(batch.id(), item.externalId().trim(),
                    item.incidentType(), item.description().trim(), status,
                    item.occurredAt(), sourceSystem);
            if (rows == 1) {
                saved++;
            } else {
                duplicates++;
            }
        }
        return new IntegrationResult(items.size(), saved, duplicates, rejected);
    }

    private String validateIncident(IncidentItem item, Map<String, BatchRef> batches) {
        if (item == null) return "Пустой элемент";
        if (isBlank(item.externalId())) return "Не указан externalId";
        if (item.externalId().trim().length() > 100) return "externalId длиннее 100 символов";
        if (isBlank(item.batchNumber())) return "Не указан batchNumber";
        if (item.incidentType() == null || !TYPE_CODE.matcher(item.incidentType()).matches()) {
            return "incidentType должен быть кодом вида TEMPERATURE_HIGH (A-Z, 0-9, _)";
        }
        if (isBlank(item.description())) return "Не указано description";
        if (item.description().length() > 1000) return "description длиннее 1000 символов";
        if (item.status() != null && !INCIDENT_STATUSES.contains(item.status())) {
            return "status должен быть OPEN, IN_PROGRESS или RESOLVED";
        }
        if (item.occurredAt() == null) return "Не указано occurredAt";
        if (item.occurredAt().isAfter(OffsetDateTime.now().plusMinutes(5))) {
            return "occurredAt в будущем";
        }
        if (!batches.containsKey(item.batchNumber().trim())) {
            return "Партия не найдена: " + item.batchNumber();
        }
        // Закрытая партия для инцидентов НЕ ошибка: статус может прийти позже закрытия.
        return null;
    }

    // ---------- Общее ----------

    private void checkSize(List<?> items) {
        if (items == null || items.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "Список items пуст");
        }
        if (items.size() > MAX_ITEMS) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "В одном запросе не больше " + MAX_ITEMS + " записей");
        }
    }

    /** Уникальные непустые номера партий из потока (null-элементы пропускаем). */
    private Set<String> numbersOf(Stream<String> numbers) {
        return numbers.filter(n -> n != null && !n.isBlank())
                .map(String::trim)
                .collect(Collectors.toSet());
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}