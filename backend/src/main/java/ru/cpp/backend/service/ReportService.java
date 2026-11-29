package ru.cpp.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.cpp.backend.dto.ReportDto;
import ru.cpp.backend.dto.ReportRowDto;
import ru.cpp.backend.exception.ApiException;
import ru.cpp.backend.repository.ReportRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

@Service
public class ReportService {

    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);
    private static final DateTimeFormatter RU_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final String[] CSV_HEADERS = {
            "Номер партии", "Птичник", "Кросс", "Дата посадки", "Дата убоя", "Дата закрытия",
            "Возраст, дн.", "Начальное поголовье", "Фактическое поголовье",
            "Сохранность, %", "Привес, г/сут", "FCR", "Выход продукции, %"};

    private final ReportRepository reportRepository;

    public ReportService(ReportRepository reportRepository) {
        this.reportRepository = reportRepository;
    }

    @Transactional(readOnly = true)
    public ReportDto build(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            String msg = "Дата начала периода не может быть позже даты окончания";
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, msg, Map.of("from", msg));
        }
        ZoneId zone = ZoneId.systemDefault();
        // Полуинтервал [from 00:00; to+1 00:00): так "по 31 марта" включает весь день 31 марта
        List<ReportRowDto> rows = reportRepository.findClosedBatches(
                        from.atStartOfDay(zone).toOffsetDateTime(),
                        to.plusDays(1).atStartOfDay(zone).toOffsetDateTime())
                .stream()
                .map(r -> toRow(r, zone))
                .toList();

        return new ReportDto(
                from, to, rows.size(),
                average(rows.stream().map(ReportRowDto::survivalPercent)),
                average(rows.stream().map(ReportRowDto::avgDailyGainG)),
                average(rows.stream().map(ReportRowDto::fcr)),
                average(rows.stream().map(ReportRowDto::productYieldPercent)),
                rows);
    }

    // ------------------------------------------------------------------ расчёт строки

    private ReportRowDto toRow(ReportRepository.RawRow r, ZoneId zone) {
        int age = (int) ChronoUnit.DAYS.between(r.plantingDate(), r.slaughterDate());

        // Привес г/сут = (средний вес при убое - вес суточного цыплёнка) / возраст
        BigDecimal gain = null;
        if (age > 0 && r.actualCount() > 0 && r.dayOldWeight() != null) {
            // промежуточное деление с 4 знаками, чтобы не округлять дважды
            BigDecimal avgWeightG = r.finalLiveWeight().multiply(THOUSAND)
                    .divide(BigDecimal.valueOf(r.actualCount()), 4, RoundingMode.HALF_UP);
            gain = avgWeightG.subtract(r.dayOldWeight())
                    .divide(BigDecimal.valueOf(age), 2, RoundingMode.HALF_UP);
        }

        // FCR = корм (кг) / живая масса (кг)
        BigDecimal fcr = null;
        String note = null;
        if (r.unknownUnitRecords() > 0) {
            note = "Неизвестная единица измерения корма";
        } else if (r.feedKg() == null) {
            note = "Нет данных о расходе корма";
        } else {
            fcr = r.feedKg().divide(r.finalLiveWeight(), 2, RoundingMode.HALF_UP);
        }

        return new ReportRowDto(
                r.batchId(), r.batchNumber(), r.houseName(), r.crossBreed(),
                r.plantingDate(), r.slaughterDate(),
                r.closedAt().atZone(zone).toLocalDate(),
                age, r.initialCount(), r.actualCount(),
                r.survivalPercent(), gain, fcr, note, r.yieldPercent());
    }

    /** Простое среднее по значениям, которые не null. Если усреднять нечего - null. */
    private static BigDecimal average(Stream<BigDecimal> values) {
        List<BigDecimal> present = values.filter(Objects::nonNull).toList();
        if (present.isEmpty()) {
            return null;
        }
        // reduce: "свернуть" список в одно значение. Начинаем с 0 и по очереди прибавляем каждое число.
        BigDecimal sum = present.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(present.size()), 2, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------ CSV

    @Transactional(readOnly = true)
    public String exportCsv(LocalDate from, LocalDate to) {
        ReportDto report = build(from, to);
        StringBuilder sb = new StringBuilder();

        sb.append(String.join(";", CSV_HEADERS)).append("\r\n");
        for (ReportRowDto r : report.rows()) {
            sb.append(String.join(";",
                    text(r.batchNumber()), text(r.houseName()), text(r.crossBreed()),
                    date(r.plantingDate()), date(r.slaughterDate()), date(r.closedDate()),
                    String.valueOf(r.ageDays()), String.valueOf(r.initialCount()),
                    String.valueOf(r.actualCount()),
                    num(r.survivalPercent()), num(r.avgDailyGainG()), num(r.fcr()),
                    num(r.productYieldPercent()))).append("\r\n");
        }
        // Итоговая строка: "Среднее", 8 пустых столбцов (2-9), затем 4 средних значения
        sb.append(String.join(";",
                "Среднее", "", "", "", "", "", "", "", "",
                num(report.avgSurvivalPercent()), num(report.avgDailyGainG()),
                num(report.avgFcr()), num(report.avgYieldPercent()))).append("\r\n");
        return sb.toString();
    }

    /** Текстовое поле для CSV: защита от формул и экранирование ; " и переводов строк. */
    private static String text(String s) {
        if (s == null) {
            return "";
        }
        String v = s;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;   // Excel не будет считать ячейку формулой
        }
        if (v.contains(";") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            v = "\"" + v.replace("\"", "\"\"") + "\"";   // кавычки внутри удваиваются
        }
        return v;
    }

    private static String date(LocalDate d) {
        return d == null ? "" : d.format(RU_DATE);
    }

    /** Число с десятичной запятой (русский Excel); null -> пустая ячейка. */
    private static String num(BigDecimal v) {
        return v == null ? "" : v.toPlainString().replace('.', ',');
    }
}