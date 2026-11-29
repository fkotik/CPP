package ru.cpp.backend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import ru.cpp.backend.entity.QualityResult;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Что вводит ОТК. Выход и сохранность он НЕ вводит: считает сервер. Веса в килограммах. */
public record SlaughterCreateRequest(

        @NotNull(message = "Укажите дату убоя")
        LocalDate slaughterDate,

        @NotNull(message = "Укажите фактическое поголовье")
        @Min(value = 1, message = "Не меньше 1 головы")
        Integer actualCount,

        // @Digits: не больше 10 цифр до запятой и 2 после (под NUMERIC(12,2))
        @NotNull(message = "Укажите живую массу")
        @DecimalMin(value = "0.01", message = "Должна быть больше нуля")
        @Digits(integer = 10, fraction = 2, message = "Не больше 2 знаков после запятой")
        BigDecimal finalLiveWeight,

        @NotNull(message = "Укажите массу продукции")
        @DecimalMin(value = "0", message = "Не может быть отрицательной")
        @Digits(integer = 10, fraction = 2, message = "Не больше 2 знаков после запятой")
        BigDecimal productOutputWeight,

        @NotNull(message = "Выберите результат контроля качества")
        QualityResult qualityResult,

        // Необязательное: без @NotNull. Если передано, то не отрицательное.
        @Min(value = 0, message = "Не может быть отрицательным")
        Integer defectCount
) {
}