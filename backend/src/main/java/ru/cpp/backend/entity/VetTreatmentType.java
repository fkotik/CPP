package ru.cpp.backend.entity;

/**
 * Тип ветеринарной обработки. Правило "нужен ли препарат" живёт ВНУТРИ enum,
 * а не в if-ах по всему коду: чтобы изменить правило, правишь одно место.
 */
public enum VetTreatmentType {
    VACCINATION("Вакцинация", true),
    TREATMENT("Лечение", true),
    EXAMINATION("Осмотр", false),
    DIAGNOSTICS("Диагностика", false);

    private final String label;
    private final boolean drugRequired;

    VetTreatmentType(String label, boolean drugRequired) {
        this.label = label;
        this.drugRequired = drugRequired;
    }

    public String getLabel() { return label; }

    public boolean isDrugRequired() { return drugRequired; }
}