package ru.cpp.backend.controller;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import ru.cpp.backend.dto.SlaughterCalcDto;
import ru.cpp.backend.dto.SlaughterCreateRequest;
import ru.cpp.backend.dto.SlaughterResultDto;
import ru.cpp.backend.service.SlaughterService;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/batches/{batchId}/slaughter-result")
public class SlaughterController {

    private final SlaughterService service;

    public SlaughterController(SlaughterService service) {
        this.service = service;
    }

    // 200 с результатом или 204 без тела, если результата ещё нет.
    // ResponseEntity даёт управлять кодом ответа вручную.
    @GetMapping
    @PreAuthorize(BatchController.VIEW)
    public ResponseEntity<SlaughterResultDto> get(@PathVariable Integer batchId) {
        return service.find(batchId)
                .map(ResponseEntity::ok)                               // есть -> 200 + тело
                .orElseGet(() -> ResponseEntity.noContent().build());  // нет -> 204
    }

    // GET .../slaughter-result/preview?actualCount=960&finalLiveWeight=2400&productOutputWeight=1750
    @GetMapping("/preview")
    @PreAuthorize("hasRole('QC')")
    public SlaughterCalcDto preview(@PathVariable Integer batchId,
                                    @RequestParam Integer actualCount,
                                    @RequestParam BigDecimal finalLiveWeight,
                                    @RequestParam BigDecimal productOutputWeight) {
        return service.preview(batchId, actualCount, finalLiveWeight, productOutputWeight);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('QC')")
    public SlaughterResultDto create(@PathVariable Integer batchId,
                                     @Valid @RequestBody SlaughterCreateRequest request,
                                     Authentication auth) {
        return service.create(batchId, request, auth.getName());
    }
}