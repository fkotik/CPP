import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import Sidebar from "../components/Sidebar";
import { ApiError, http } from "../api/http";
import { fetchBatches, fetchMeta } from "../api/batches";
import type { BatchRow, Meta } from "../api/batches";
import { useAuth } from "../auth/AuthContext";
import "./Batches.css";

const today = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(
    d.getDate(),
  ).padStart(2, "0")}`;
};

/* Имена полей тела POST /api/batches/{id}/vet-treatments — «сверить».
   Если бэк ждёт другие имена, правится только эта функция. */
function buildBody(v: {
  type: string;
  date: string;
  drugName: string;
  dosage: string;
  notes: string;
}) {
  return {
    treatmentType: v.type,
    treatmentDate: v.date,
    drugName: v.drugName.trim() || null,
    dosage: v.dosage.trim() || null,
    notes: v.notes.trim() || null,
  };
}

function VetRecord() {
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const { user } = useAuth();

  // справочники и партии
  const [meta, setMeta] = useState<Meta | null>(null);
  const [batches, setBatches] = useState<BatchRow[]>([]);
  const [loadError, setLoadError] = useState("");

  // поля формы
  const [batchId, setBatchId] = useState(params.get("batch") ?? "");
  const [date, setDate] = useState(today());
  const [type, setType] = useState("");
  const [drugName, setDrugName] = useState("");
  const [dosage, setDosage] = useState("");
  const [notes, setNotes] = useState("");

  // ошибки и отправка
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let cancelled = false;
    Promise.all([fetchMeta(), fetchBatches({})])
      .then(([m, list]) => {
        if (cancelled) return;
        setMeta(m);
        // запись нельзя добавить в закрытую партию (бэк вернёт 409)
        setBatches(list.filter((b) => b.statusCode !== "CLOSED"));
      })
      .catch((err) => {
        if (!cancelled)
          setLoadError(
            err instanceof ApiError
              ? err.message
              : "Не удалось загрузить данные",
          );
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const types = meta?.vetTreatmentTypes ?? [];
  // пока пользователь не выбрал, берём первый тип из справочника
  const typeCode = type || types[0]?.code || "";
  const drugRequired =
    types.find((t) => t.code === typeCode)?.drugRequired ?? false;

  const statusLabel = (b: BatchRow) =>
    meta?.statuses.find((s) => s.code === b.statusCode)?.label || b.statusLabel;

  const handleSubmit = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    if (saving) return;

    // быстрая проверка до запроса; окончательно проверяет бэкенд
    const local: Record<string, string> = {};
    if (!batchId) local.batch = "Выберите партию";
    if (!date) local.date = "Укажите дату";
    if (drugRequired && !drugName.trim()) local.drugName = "Укажите препарат";
    if (drugRequired && !dosage.trim()) local.dosage = "Укажите дозировку";
    setFieldErrors(local);
    setFormError("");
    if (Object.keys(local).length > 0) return;

    setSaving(true);
    try {
      await http(`/api/batches/${batchId}/vet-treatments`, {
        method: "POST",
        body: buildBody({ type: typeCode, date, drugName, dosage, notes }),
      });
      navigate(`/batches/${batchId}`); // в паспорт, где запись видна в истории
    } catch (err) {
      setSaving(false);
      if (err instanceof ApiError) {
        if (err.status === 422) setFieldErrors(err.fieldErrors);
        setFormError(err.message); // 409 и остальные — уведомлением
      } else {
        setFormError("Не удалось сохранить запись");
      }
    }
  };

  // ключи, для которых в форме нет места под подсказку, показываем общим списком
  const SHOWN = ["batch", "date", "drugName", "dosage"];
  const otherErrors = Object.entries(fieldErrors).filter(
    ([k]) => !SHOWN.includes(k),
  );

  const err = (key: string) =>
    fieldErrors[key] ? (
      <div className="field__error">{fieldErrors[key]}</div>
    ) : null;
  const bad = (key: string) => (fieldErrors[key] ? "is-invalid" : undefined);

  return (
    <div className="page">
      <Sidebar />

      <main className="content">
        <header className="content__header">
          <div>
            <h1>Ветеринарная запись</h1>
            <p>
              Обработка, вакцинация или осмотр. Запись автоматически привяжется
              к вашей учётной записи.
            </p>
          </div>
        </header>

        {(loadError || formError) && (
          <div className="form-alert" role="alert">
            {loadError || formError}
            {otherErrors.length > 0 && (
              <ul>
                {otherErrors.map(([k, m]) => (
                  <li key={k}>
                    {k}: {m}
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}

        <form onSubmit={handleSubmit} noValidate>
          <section className="form-card">
            <div className="form-grid">
              {/* Партия */}
              <div className="field field--full">
                <label htmlFor="batch">
                  Партия <span className="req">*</span>
                </label>
                <select
                  id="batch"
                  className={bad("batch")}
                  value={batchId}
                  onChange={(e) => setBatchId(e.target.value)}
                >
                  <option value="" disabled>
                    Выберите партию...
                  </option>
                  {batches.map((b) => (
                    <option key={b.id} value={b.id}>
                      {b.number} · {statusLabel(b)}
                    </option>
                  ))}
                </select>
                {err("batch")}
              </div>

              {/* Дата и тип */}
              <div className="field">
                <label htmlFor="date">
                  Дата проведения <span className="req">*</span>
                </label>
                <input
                  id="date"
                  type="date"
                  className={bad("date")}
                  value={date}
                  max={today()}
                  onChange={(e) => setDate(e.target.value)}
                />
                {err("date")}
              </div>

              <div className="field">
                <label htmlFor="type">
                  Тип мероприятия <span className="req">*</span>
                </label>
                <select
                  id="type"
                  value={typeCode}
                  onChange={(e) => setType(e.target.value)}
                >
                  {types.map((t) => (
                    <option key={t.code} value={t.code}>
                      {t.label}
                    </option>
                  ))}
                </select>
              </div>

              {/* Препарат и дозировка */}
              <div className="field">
                <label htmlFor="drug">
                  Наименование препарата{" "}
                  {drugRequired && <span className="req">*</span>}
                </label>
                <input
                  id="drug"
                  className={bad("drugName")}
                  placeholder="Нобилис Гамборо"
                  value={drugName}
                  onChange={(e) => setDrugName(e.target.value)}
                />
                {err("drugName")}
              </div>

              <div className="field">
                <label htmlFor="dosage">
                  Дозировка {drugRequired && <span className="req">*</span>}
                </label>
                <input
                  id="dosage"
                  className={bad("dosage")}
                  placeholder="1 доза/гол."
                  value={dosage}
                  onChange={(e) => setDosage(e.target.value)}
                />
                {err("dosage")}
              </div>

              {/* Ответственный (подставляется на сервере, здесь только показ) */}
              <div className="field field--full">
                <label htmlFor="responsible">Ответственный</label>
                <input
                  id="responsible"
                  value={user?.fullName ?? ""}
                  disabled
                  readOnly
                />
              </div>

              {/* Примечания */}
              <div className="field field--full">
                <label htmlFor="notes">Примечания</label>
                <textarea
                  id="notes"
                  rows={3}
                  value={notes}
                  onChange={(e) => setNotes(e.target.value)}
                />
              </div>
            </div>
          </section>

          <div className="form-actions">
            <button
              type="button"
              className="btn-secondary"
              onClick={() => navigate("/batches")}
            >
              Отмена
            </button>
            <button type="submit" className="btn-primary" disabled={saving}>
              {saving ? "Сохранение…" : "Сохранить запись"}
            </button>
          </div>
        </form>
      </main>
    </div>
  );
}

export default VetRecord;
