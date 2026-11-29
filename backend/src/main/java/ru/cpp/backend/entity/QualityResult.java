package ru.cpp.backend.entity;

/** Результат контроля качества. Имена совпадают с CHECK в V2. */
public enum QualityResult {
    COMPLIANT("Соответствует"),
    WITH_REMARKS("С замечаниями"),
    REJECT("Брак");

    private final String label;

    QualityResult(String label) { this.label = label; }

    public String getLabel() { return label; }
}