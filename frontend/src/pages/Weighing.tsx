import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import Sidebar from "../components/Sidebar";
import { ApiError, http } from "../api/http";
import { fetchBatches } from "../api/batches";
import type { BatchRow } from "../api/batches";
import "./Batches.css";

const iso = (d: Date) =>
  `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(
    d.getDate(),
  ).padStart(2, "0")}`;

/** 1234.5 → "1 234,5"; со знаком для отклонений */
const fmt = (n: number, signed = false) =>
  (signed && n > 0 ? "+" : "") +
  n.toLocaleString("ru-RU", { maximumFractionDigits: 2 });

const num = (...vals: unknown[]): number | null => {
  for (const v of vals) {
    if (typeof v === "number" && Number.isFinite(v)) return v;
    if (typeof v === "string" && v.trim() !== "" && Number.isFinite(Number(v)))
      return Number(v);
  }
  return null;
};

/* ---------- Ответ preview ---------- */
interface Preview {
  age: number | null;
  plan: number | null; // плановая масса, г
  devG: number | null; // отклонение, г
  devPct: number | null; // отклонение, %
  alert: boolean | null;
}

/* Имена полей ответа preview в PDF не названы, поэтому разбор терпимый.
   Если в расчётном блоке остаются «—», пришлите Response запроса preview. */
function toPreview(raw: unknown): Preview {
  const r = (raw ?? {}) as Record<string, unknown>;
  return {
    age: num(r.ageDays, r.age),
    plan: num(
      r.plannedWeight,
      r.plannedAvgWeight,
      r.planWeight,
      r.plannedWeightGrams,
      r.planned,
    ),
    devG: num(r.deviationGrams, r.deviationG, r.deviation, r.deviationAbs),
    devPct: num(r.deviationPercent, r.deviationPct, r.deviationPercentage),
    alert: typeof r.alert === "boolean" ? r.alert : null,
  };
}

/* Ключи fieldErrors от бэка → ключи полей формы */
const FIELD_ALIAS: Record<string, string> = {
  weighingDate: "date",
  sampleSize: "sample",
  actualAvgWeight: "weight",
};
const SHOWN = ["batch", "date", "sample", "weight"];

export default function Weighing() {
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const today = iso(new Date());

  // партии (только GROWING и WEIGHING, так требует бэкенд)
  const [batches, setBatches] = useState<BatchRow[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [loadError, setLoadError] = useState("");

  // поля формы
  const [batchId, setBatchId] = useState(params.get("batch") ?? "");
  const [date, setDate] = useState(today);
  const [sample, setSample] = useState("");
  const [weight, setWeight] = useState("");

  // расчёт с бэка
  const [preview, setPreview] = useState<Preview | null>(null);
  const [previewError, setPreviewError] = useState("");

  // ошибки и отправка
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);

  const batch = batches.find((b) => String(b.id) === batchId);

  /* Список партий */
  useEffect(() => {
    let cancelled = false;
    Promise.all([
      fetchBatches({ status: "GROWING" }),
      fetchBatches({ status: "WEIGHING" }),
    ])
      .then(([a, b]) => {
        if (cancelled) return;
        setBatches(
          [...a, ...b].sort((x, y) => x.number.localeCompare(y.number)),
        );
        setLoaded(true);
      })
      .catch((err) => {
        if (cancelled) return;
        setLoadError(
          err instanceof ApiError ? err.message : "Не удалось загрузить партии",
        );
        setLoaded(true);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  /* Предпросмотр расчёта: запрос к бэкенду с задержкой 400 мс */
  useEffect(() => {
    const w = parseFloat(weight.replace(",", "."));
    if (!batchId || !date || !Number.isFinite(w) || w <= 0) {
      setPreview(null);
      setPreviewError("");
      return;
    }

    let cancelled = false;
    const timer = setTimeout(() => {
      const qs = new URLSearchParams({
        weighingDate: date,
        actualAvgWeight: String(w),
      });
      http<unknown>(`/api/batches/${batchId}/weighings/preview?${qs}`)
        .then((raw) => {
          if (cancelled) return;
          setPreview(toPreview(raw));
          setPreviewError("");
        })
        .catch((err) => {
          if (cancelled) return;
          setPreview(null);
          // например: возраст больше 56 дней, дата раньше посадки
          setPreviewError(
            err instanceof ApiError ? err.message : "Не удалось рассчитать",
          );
        });
    }, 400);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [batchId, date, weight]);

  const validate = () => {
    const e: Record<string, string> = {};
    if (!batchId) e.batch = "Выберите партию";
    if (!date) e.date = "Укажите дату взвешивания";
    const s = Number(sample);
    if (!sample || !Number.isInteger(s) || s < 1)
      e.sample = "Введите целое число больше 0";
    const w = parseFloat(weight.replace(",", "."));
    if (!weight.trim() || !Number.isFinite(w) || w <= 0)
      e.weight = "Введите массу больше 0";
    return e;
  };

  const handleSubmit = async (ev: FormEvent<HTMLFormElement>) => {
    ev.preventDefault();
    if (saving) return;

    const local = validate();
    setErrors(local);
    setFormError("");
    if (Object.keys(local).length > 0) return;

    setSaving(true);
    try {
      await http(`/api/batches/${batchId}/weighings`, {
        method: "POST",
        body: {
          weighingDate: date,
          actualAvgWeight: parseFloat(weight.replace(",", ".")),
          sampleSize: Number(sample),
        },
      });
      navigate(`/batches/${batchId}`);
    } catch (err) {
      setSaving(false);
      if (!(err instanceof ApiError)) {
        setFormError("Не удалось сохранить взвешивание");
        return;
      }
      if (err.status === 422) {
        const mapped: Record<string, string> = {};
        for (const [k, msg] of Object.entries(err.fieldErrors)) {
          mapped[FIELD_ALIAS[k] ?? k] = msg;
        }
        setErrors(mapped);
      }
      setFormError(err.message);
    }
  };

  const otherErrors = Object.entries(errors).filter(
    ([k]) => !SHOWN.includes(k),
  );
  const err = (key: string) =>
    errors[key] ? <div className="field__error">{errors[key]}</div> : null;
  const bad = (key: string) => (errors[key] ? "is-invalid" : undefined);

  const alert =
    preview !== null &&
    (preview.alert ??
      (preview.devPct !== null && Math.abs(preview.devPct) > 5));
  const alertCls = alert ? "calc__value--alert" : "";

  return (
    <div className="page">
      <Sidebar />

      <main className="content">
        <header className="content__header">
          <div>
            <h1>Контрольное взвешивание</h1>
            <p>
              Возраст, плановая масса и отклонение рассчитываются автоматически.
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
          <div className="form-card">
            <div className="form-grid">
              {/* field--wide и field--full: подойдёт тот, что есть в вашем CSS */}
              <div className="field field--wide field--full">
                <label htmlFor="batch">
                  Партия <span className="req">*</span>
                </label>
                <select
                  id="batch"
                  className={bad("batch")}
                  value={batchId}
                  onChange={(e) => setBatchId(e.target.value)}
                >
                  <option value="">Выберите партию…</option>
                  {batches.map((b) => (
                    <option key={b.id} value={b.id}>
                      {b.number} · {b.statusLabel}
                    </option>
                  ))}
                </select>
                {loaded && !loadError && batches.length === 0 && (
                  <span className="field__hint">
                    Нет партий в статусе «Выращивание» или «Взвешивание».
                  </span>
                )}
                {err("batch")}
              </div>

              <div className="field">
                <label htmlFor="date">
                  Дата взвешивания <span className="req">*</span>
                </label>
                <input
                  id="date"
                  type="date"
                  className={bad("date")}
                  value={date}
                  min={batch?.plantedDate}
                  max={today}
                  onChange={(e) => setDate(e.target.value)}
                />
                {err("date")}
              </div>

              <div className="field">
                <label htmlFor="sample">
                  Размер выборки, гол. <span className="req">*</span>
                </label>
                <input
                  id="sample"
                  type="number"
                  inputMode="numeric"
                  min={1}
                  className={bad("sample")}
                  placeholder="200"
                  value={sample}
                  onChange={(e) => setSample(e.target.value)}
                />
                {err("sample")}
              </div>

              <div className="field field--wide field--full">
                <label htmlFor="weight">
                  Фактическая средняя масса, г <span className="req">*</span>
                </label>
                <input
                  id="weight"
                  type="number"
                  inputMode="decimal"
                  min={1}
                  step="any"
                  className={bad("weight")}
                  placeholder="1480"
                  value={weight}
                  onChange={(e) => setWeight(e.target.value)}
                />
                {err("weight")}
              </div>

              <div className="calc">
                <div>
                  <div className="calc__label">Возраст</div>
                  <div className="calc__value">
                    {preview?.age != null ? `${preview.age} дн.` : "—"}
                  </div>
                </div>
                <div>
                  <div className="calc__label">План, г</div>
                  <div className="calc__value">
                    {preview?.plan != null ? fmt(preview.plan) : "—"}
                  </div>
                </div>
                <div>
                  <div className="calc__label">Отклонение, г</div>
                  <div className={`calc__value ${alertCls}`}>
                    {preview?.devG != null ? fmt(preview.devG, true) : "—"}
                  </div>
                </div>
                <div>
                  <div className="calc__label">Отклонение, %</div>
                  <div className={`calc__value ${alertCls}`}>
                    {preview?.devPct != null
                      ? `${fmt(preview.devPct, true)} %`
                      : "—"}
                  </div>
                </div>
              </div>

              {previewError && (
                <p className="field__hint field--wide field--full">
                  {previewError}
                </p>
              )}
            </div>
          </div>

          <div className="form-actions">
            <button
              type="button"
              className="btn-secondary"
              onClick={() =>
                navigate(batchId ? `/batches/${batchId}` : "/batches")
              }
            >
              Отмена
            </button>
            <button type="submit" className="btn-primary" disabled={saving}>
              {saving ? "Сохранение…" : "Сохранить"}
            </button>
          </div>
        </form>
      </main>
    </div>
  );
}
