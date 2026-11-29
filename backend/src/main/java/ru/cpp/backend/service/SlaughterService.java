package ru.cpp.backend.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.cpp.backend.dto.SlaughterCalcDto;
import ru.cpp.backend.dto.SlaughterCreateRequest;
import ru.cpp.backend.dto.SlaughterResultDto;
import ru.cpp.backend.entity.AppUser;
import ru.cpp.backend.entity.Batch;
import ru.cpp.backend.entity.BatchStatus;
import ru.cpp.backend.entity.SlaughterResult;
import ru.cpp.backend.exception.ApiException;
import ru.cpp.backend.repository.AppUserRepository;
import ru.cpp.backend.repository.BatchRepository;
import ru.cpp.backend.repository.SlaughterResultRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Service
public class SlaughterService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final SlaughterResultRepository slaughterRepository;
    private final BatchRepository batchRepository;
    private final AppUserRepository userRepository;

    public SlaughterService(SlaughterResultRepository slaughterRepository,
                            BatchRepository batchRepository,
                            AppUserRepository userRepository) {
        this.slaughterRepository = slaughterRepository;
        this.batchRepository = batchRepository;
        this.userRepository = userRepository;
    }

    /** Optional.empty() = результата ещё нет. Контроллер превратит это в 204. */
    @Transactional(readOnly = true)
    public Optional<SlaughterResultDto> find(Integer batchId) {
        if (!batchRepository.existsById(batchId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Партия не найдена");
        }
        return slaughterRepository.findByBatch_Id(batchId).map(SlaughterResultDto::from);
    }

    /** Только считает (для формы). Статус и дату не проверяет: это не запись. */
    @Transactional(readOnly = true)
    public SlaughterCalcDto preview(Integer batchId, int actualCount,
                                    BigDecimal finalLiveWeight, BigDecimal productOutputWeight) {
        return calculate(findBatch(batchId), actualCount, finalLiveWeight, productOutputWeight);
    }

    @Transactional
    public SlaughterResultDto create(Integer batchId, SlaughterCreateRequest req, String login) {
        AppUser user = userRepository.findByLogin(login)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Пользователь не найден"));
        Batch batch = findBatch(batchId);

        // 1. статус
        if (batch.getStatus() != BatchStatus.SLAUGHTER) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Результат убоя вносится только в статусе «Убой», сейчас партия в статусе «"
                            + batch.getStatus().getLabel() + "»");
        }
        // 2. уже внесён?
        if (slaughterRepository.existsByBatch_Id(batchId)) {
            throw new ApiException(HttpStatus.CONFLICT, "Результат убоя для этой партии уже внесён");
        }
        // 3. поля
        if (req.slaughterDate().isBefore(batch.getPlantingDate())) {
            throw fieldError("slaughterDate",
                    "Дата убоя раньше даты посадки (" + batch.getPlantingDate() + ")");
        }
        if (req.slaughterDate().isAfter(LocalDate.now())) {
            throw fieldError("slaughterDate", "Дата убоя не может быть в будущем");
        }
        if (req.defectCount() != null && req.defectCount() > req.actualCount()) {
            throw fieldError("defectCount", "Не больше фактического поголовья (" + req.actualCount() + ")");
        }

        SlaughterCalcDto calc = calculate(batch, req.actualCount(),
                req.finalLiveWeight(), req.productOutputWeight());

        SlaughterResult r = new SlaughterResult();
        r.setBatch(batch);
        r.setSlaughterDate(req.slaughterDate());
        r.setActualCount(req.actualCount());
        r.setFinalLiveWeight(req.finalLiveWeight().setScale(2, RoundingMode.HALF_UP));
        r.setProductOutputWeight(req.productOutputWeight().setScale(2, RoundingMode.HALF_UP));
        r.setProductYieldPercent(calc.productYieldPercent());
        r.setSurvivalRatePercent(calc.survivalRatePercent());
        r.setQualityResult(req.qualityResult());
        r.setDefectCount(req.defectCount());
        r.setResponsible(user);

        try {
            // saveAndFlush: INSERT сразу, чтобы нарушение UNIQUE поймать здесь.
            // Нужно на случай, когда два запроса одновременно прошли проверку exists... выше.
            slaughterRepository.saveAndFlush(r);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Результат убоя для этой партии уже внесён");
        }
        return SlaughterResultDto.from(r);
    }

    // ------------------------------------------------------------------ расчёт

    private SlaughterCalcDto calculate(Batch batch, int actualCount,
                                       BigDecimal live, BigDecimal output) {
        // Собираем ВСЕ ошибки сразу, чтобы форма подсветила все поля за один раз
        Map<String, String> errors = new LinkedHashMap<>();
        if (actualCount < 1) {
            errors.put("actualCount", "Не меньше 1 головы");
        } else if (actualCount > batch.getInitialCount()) {
            errors.put("actualCount", "Не больше начального поголовья (" + batch.getInitialCount() + ")");
        }
        if (live.signum() <= 0) {
            errors.put("finalLiveWeight", "Должна быть больше нуля");
        }
        if (output.signum() < 0) {
            errors.put("productOutputWeight", "Не может быть отрицательной");
        } else if (live.signum() > 0 && output.compareTo(live) > 0) {
            errors.put("productOutputWeight",
                    "Не больше живой массы (" + live.stripTrailingZeros().toPlainString() + " кг)");
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "Проверьте заполнение полей", errors);
        }

        BigDecimal yield = output.multiply(HUNDRED).divide(live, 2, RoundingMode.HALF_UP);
        BigDecimal survival = BigDecimal.valueOf(actualCount).multiply(HUNDRED)
                .divide(BigDecimal.valueOf(batch.getInitialCount()), 2, RoundingMode.HALF_UP);

        return new SlaughterCalcDto(yield, survival, batch.getInitialCount() - actualCount);
    }

    private Batch findBatch(Integer id) {
        return batchRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Партия не найдена"));
    }

    private static ApiException fieldError(String field, String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, message, Map.of(field, message));
    }
}