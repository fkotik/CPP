package ru.cpp.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.cpp.backend.dto.VetTreatmentCreateRequest;
import ru.cpp.backend.dto.VetTreatmentDto;
import ru.cpp.backend.entity.AppUser;
import ru.cpp.backend.entity.Batch;
import ru.cpp.backend.entity.BatchStatus;
import ru.cpp.backend.entity.VetTreatment;
import ru.cpp.backend.exception.ApiException;
import ru.cpp.backend.repository.AppUserRepository;
import ru.cpp.backend.repository.BatchRepository;
import ru.cpp.backend.repository.VetTreatmentRepository;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class VetTreatmentService {

    private final VetTreatmentRepository treatmentRepository;
    private final BatchRepository batchRepository;
    private final AppUserRepository userRepository;

    public VetTreatmentService(VetTreatmentRepository treatmentRepository,
                               BatchRepository batchRepository,
                               AppUserRepository userRepository) {
        this.treatmentRepository = treatmentRepository;
        this.batchRepository = batchRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<VetTreatmentDto> list(Integer batchId) {
        if (!batchRepository.existsById(batchId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Партия не найдена");
        }
        return treatmentRepository.findByBatch_IdOrderByTreatmentDateDescIdDesc(batchId)
                .stream()
                .map(VetTreatmentDto::from)
                .toList();
    }

    @Transactional
    public VetTreatmentDto create(Integer batchId, VetTreatmentCreateRequest req, String login) {
        AppUser user = userRepository.findByLogin(login)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Пользователь не найден"));
        Batch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Партия не найдена"));

        if (batch.getStatus() == BatchStatus.CLOSED) {
            throw new ApiException(HttpStatus.CONFLICT, "Партия закрыта, добавлять записи нельзя");
        }

        // --- дата ---
        if (req.treatmentDate().isBefore(batch.getPlantingDate())) {
            throw fieldError("treatmentDate",
                    "Дата обработки раньше даты посадки (" + batch.getPlantingDate() + ")");
        }
        if (req.treatmentDate().isAfter(LocalDate.now())) {
            throw fieldError("treatmentDate", "Дата обработки не может быть в будущем");
        }

        // --- препарат и дозировка ---
        String drug = blankToNull(req.drugName());
        String dosage = blankToNull(req.dosage());

        if (req.treatmentType().isDrugRequired()) {
            // LinkedHashMap помнит порядок добавления: поля в ответе идут в том же порядке, что в форме
            Map<String, String> errors = new LinkedHashMap<>();
            if (drug == null) {
                errors.put("drugName", "Укажите препарат");
            }
            if (dosage == null) {
                errors.put("dosage", "Укажите дозировку");
            }
            if (!errors.isEmpty()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Для типа «" + req.treatmentType().getLabel() + "» препарат и дозировка обязательны",
                        errors);
            }
        }

        VetTreatment t = new VetTreatment();
        t.setBatch(batch);
        t.setTreatmentDate(req.treatmentDate());
        t.setTreatmentType(req.treatmentType());
        t.setDrugName(drug);
        t.setDosage(dosage);
        t.setMethod(blankToNull(req.method()));
        t.setNotes(blankToNull(req.notes()));
        t.setResponsible(user);   // всегда текущий пользователь

        treatmentRepository.save(t);   // новый объект -> save нужен (см. задание 5 из Шага 8)
        return VetTreatmentDto.from(t);
    }

    /** "  текст " -> "текст", "   " или null -> null. */
    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String trimmed = s.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static ApiException fieldError(String field, String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, message, Map.of(field, message));
    }
}