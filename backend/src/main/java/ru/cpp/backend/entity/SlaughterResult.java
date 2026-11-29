package ru.cpp.backend.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "slaughter_result")
public class SlaughterResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "slaughter_result_id")
    private Integer id;

    // @OneToOne: у партии не больше одного результата. unique = true отражает UNIQUE в БД.
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false, unique = true)
    private Batch batch;

    @Column(name = "slaughter_date", nullable = false)
    private LocalDate slaughterDate;

    @Column(name = "actual_count", nullable = false)
    private int actualCount;

    // килограммы
    @Column(name = "final_live_weight", nullable = false, precision = 12, scale = 2)
    private BigDecimal finalLiveWeight;

    @Column(name = "product_output_weight", nullable = false, precision = 12, scale = 2)
    private BigDecimal productOutputWeight;

    @Column(name = "product_yield_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal productYieldPercent;

    @Column(name = "survival_rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal survivalRatePercent;

    @Enumerated(EnumType.STRING)
    @Column(name = "quality_result", nullable = false, length = 20)
    private QualityResult qualityResult;

    // Integer, а не int: поле необязательное, значит, может быть null (у int null не бывает)
    @Column(name = "defect_count")
    private Integer defectCount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "responsible_user_id", nullable = false)
    private AppUser responsible;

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

    public LocalDate getSlaughterDate() { return slaughterDate; }
    public void setSlaughterDate(LocalDate slaughterDate) { this.slaughterDate = slaughterDate; }

    public int getActualCount() { return actualCount; }
    public void setActualCount(int actualCount) { this.actualCount = actualCount; }

    public BigDecimal getFinalLiveWeight() { return finalLiveWeight; }
    public void setFinalLiveWeight(BigDecimal v) { this.finalLiveWeight = v; }

    public BigDecimal getProductOutputWeight() { return productOutputWeight; }
    public void setProductOutputWeight(BigDecimal v) { this.productOutputWeight = v; }

    public BigDecimal getProductYieldPercent() { return productYieldPercent; }
    public void setProductYieldPercent(BigDecimal v) { this.productYieldPercent = v; }

    public BigDecimal getSurvivalRatePercent() { return survivalRatePercent; }
    public void setSurvivalRatePercent(BigDecimal v) { this.survivalRatePercent = v; }

    public QualityResult getQualityResult() { return qualityResult; }
    public void setQualityResult(QualityResult qualityResult) { this.qualityResult = qualityResult; }

    public Integer getDefectCount() { return defectCount; }
    public void setDefectCount(Integer defectCount) { this.defectCount = defectCount; }

    public AppUser getResponsible() { return responsible; }
    public void setResponsible(AppUser responsible) { this.responsible = responsible; }

    public Instant getCreatedAt() { return createdAt; }
}