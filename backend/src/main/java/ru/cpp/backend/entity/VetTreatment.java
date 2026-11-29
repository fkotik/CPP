package ru.cpp.backend.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "vet_treatment")
public class VetTreatment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "treatment_id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false)
    private Batch batch;

    @Column(name = "treatment_date", nullable = false)
    private LocalDate treatmentDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "treatment_type", nullable = false, length = 20)
    private VetTreatmentType treatmentType;

    @Column(name = "drug_name", length = 200)
    private String drugName;

    @Column(name = "dosage", length = 100)
    private String dosage;

    @Column(name = "method", length = 100)
    private String method;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "responsible_user_id", nullable = false)
    private AppUser responsible;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Integer getId() { return id; }

    public Batch getBatch() { return batch; }
    public void setBatch(Batch batch) { this.batch = batch; }

    public LocalDate getTreatmentDate() { return treatmentDate; }
    public void setTreatmentDate(LocalDate treatmentDate) { this.treatmentDate = treatmentDate; }

    public VetTreatmentType getTreatmentType() { return treatmentType; }
    public void setTreatmentType(VetTreatmentType treatmentType) { this.treatmentType = treatmentType; }

    public String getDrugName() { return drugName; }
    public void setDrugName(String drugName) { this.drugName = drugName; }

    public String getDosage() { return dosage; }
    public void setDosage(String dosage) { this.dosage = dosage; }

    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }

    public AppUser getResponsible() { return responsible; }
    public void setResponsible(AppUser responsible) { this.responsible = responsible; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public Instant getCreatedAt() { return createdAt; }
}