package ru.cpp.backend.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import ru.cpp.backend.dto.VetTreatmentCreateRequest;
import ru.cpp.backend.dto.VetTreatmentDto;
import ru.cpp.backend.service.VetTreatmentService;

import java.util.List;

@RestController
@RequestMapping("/api/batches/{batchId}/vet-treatments")
public class VetTreatmentController {

    private final VetTreatmentService service;

    public VetTreatmentController(VetTreatmentService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(BatchController.VIEW)
    public List<VetTreatmentDto> list(@PathVariable Integer batchId) {
        return service.list(batchId);
    }

    // Создавать может только ветврач. Руководителю и остальным это не нужно.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('VET')")
    public VetTreatmentDto create(@PathVariable Integer batchId,
                                  @Valid @RequestBody VetTreatmentCreateRequest request,
                                  Authentication auth) {
        return service.create(batchId, request, auth.getName());
    }
}