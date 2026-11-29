package ru.cpp.backend.dto;

import ru.cpp.backend.entity.BatchStatus;
import ru.cpp.backend.entity.QualityResult;
import ru.cpp.backend.entity.VetTreatmentType;
import ru.cpp.backend.service.CrossBreeds;

import java.util.Arrays;
import java.util.List;

/** Справочники для выпадающих списков. Растёт по мере появления форм. */
public record BatchMetaDto(List<String> crossBreeds,
                           List<StatusOption> statuses,
                           List<VetTypeOption> vetTreatmentTypes,
                           List<StatusOption> qualityResults) {

    // StatusOption (код + подпись) подходит и для статусов, и для качества убоя
    public record StatusOption(String code, String label) {
    }

    public record VetTypeOption(String code, String label, boolean drugRequired) {
    }

    public static BatchMetaDto build() {
        List<StatusOption> statuses = Arrays.stream(BatchStatus.values())
                .map(s -> new StatusOption(s.name(), s.getLabel()))
                .toList();
        List<VetTypeOption> vetTypes = Arrays.stream(VetTreatmentType.values())
                .map(t -> new VetTypeOption(t.name(), t.getLabel(), t.isDrugRequired()))
                .toList();
        List<StatusOption> quality = Arrays.stream(QualityResult.values())
                .map(q -> new StatusOption(q.name(), q.getLabel()))
                .toList();
        return new BatchMetaDto(CrossBreeds.ALL, statuses, vetTypes, quality);
    }
}