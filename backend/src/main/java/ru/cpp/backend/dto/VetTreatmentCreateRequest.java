package ru.cpp.backend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ru.cpp.backend.entity.VetTreatmentType;

import java.time.LocalDate;

/**
 * Что вводит ветврач. Ответственного в запросе НЕТ: его берём из сессии,
 * иначе можно было бы подставить чужую фамилию. Обязательность препарата/дозировки
 * зависит от типа, поэтому проверяется в сервисе, а не аннотациями.
 */
public record VetTreatmentCreateRequest(

        @NotNull(message = "Укажите дату обработки")
        LocalDate treatmentDate,

        // Неизвестное значение ("ABC") Jackson не сможет превратить в enum -> общий ответ 400
        @NotNull(message = "Выберите тип обработки")
        VetTreatmentType treatmentType,

        @Size(max = 200, message = "Не длиннее 200 символов")
        String drugName,

        @Size(max = 100, message = "Не длиннее 100 символов")
        String dosage,

        @Size(max = 100, message = "Не длиннее 100 символов")
        String method,

        @Size(max = 2000, message = "Не длиннее 2000 символов")
        String notes
) {
}