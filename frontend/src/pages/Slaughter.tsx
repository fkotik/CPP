import { useEffect, useState } from "react";
import type { FormEvent, ReactNode } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import Sidebar from "../components/Sidebar";
import { ApiError, http } from "../api/http";
import { fetchBatches, fetchMeta } from "../api/batches";
import type { BatchRow, Option } from "../api/batches";
import "./Batches.css";
import "./Slaughter.css";

function todayLocal(): string {
  const d = new Date();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${d.getFullYear()}-${m}-${day}`;
}

/** "12,5" или "12.5" → число */
function num(value: string): number {
  return parseFloat(value.trim().replace(",", "."));
}

function pct(value: number): string {
  return (
    value.toLocaleString("ru-RU", {
      minimumFractionDigits: 2,
      maximumFractionDigits: 2,
    }) + " %"
  );
}

/** первое значение, которое является числом */
const pick = (...vals: unknown[]): number | null => {
  for (const v of vals) {
    if (typeof v === "number" && Number.isFinite(v)) return v;
    if (typeof v === "string" && v.trim() !== "" && Number.isFinite(Number(v)))
      return Number(v);
  }
  return null;
};

/* ---------- Ответ preview ----------
   Имена полей в описании бэкенда не названы, поэтому разбор терпимый.
   Если в расчётном блоке остаются «—», пришлите Response запроса preview. */
interface Preview {
  survival: number | null;
  yieldPct: number | null;
}

function toPreview(raw: unknown): Preview {
  const r = (raw ?? {}) as Record<string, unknown>;
  return {
    survival: pick(r.survivalPercent, r.survival, r.survivalRate),
    yieldPct: pick(
      r.productYieldPercent,
      r.yieldPercent,
      r.outputYieldPercent,
      r.productYield,
      r.outputPercent,
      r.yield,
    ),
  };
}

/* ---------- Тело POST ----------
   actualCount, finalLiveWeight, productOutputWeight (кг, без перевода)
   и defectCount названы в описании. Остальные имена угаданы,
   лишние поля сервер игнорирует. Правится только эта функция. */
function buildBody(v: {
  date: string;
  count: number;
  liveKg: number;
  productKg: number;
  defects: number | undefined;
  quality: string;
}) {
  return {
    slaughterDate: v.date,
    actualCount: v.count,
    finalLiveWeight: v.liveKg,
    productOutputWeight: v.productKg,
    defectCount: v.defects,
    qualityResult: v.quality,
    qualityControlResult: v.quality,
  };
}

/* Ключи fieldErrors от бэка → ключи полей формы */
const FIELD_ALIAS: Record<string, string> = {
  slaughterDate: "date",
  actualCount: "count",
  finalLiveWeight: "live",
  productOutputWeight: "product",
  defectCount: "defects",
  qualityResult: "quality",
  qualityControlResult: "quality",
  quality: "quality",
};
const SHOWN = [
  "batch",
  "date",
  "count",
  "live",
  "product",
  "defects",
  "quality",
];

type FieldProps = {
  id: string;
  label: string;
  error?: string;
  full?: boolean;
  optional?: boolean;
  children: ReactNode;
};

function Field({ id, label, error, full, optional, children }: FieldProps) {
  return (
    <div className={"field" + (full ? " field--full" : "")}>
      <label htmlFor={id}>
        {label} {!optional && <span className="sl-req">*</span>}
      </label>
      {children}
      {error && <div className="sl-error">{error}</div>}
    </div>
  );
}

function Slaughter() {
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const presetId = params.get("batch") ?? "";

  // справочники и список партий
  const [batches, setBatches] = useState<BatchRow[]>([]);
  const [qualities, setQualities] = useState<Option[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [notice, setNotice] = useState("");

  // поля формы
  const [batchId, setBatchId] = useState(presetId);
  const [date, setDate] = useState(todayLocal());
  const [count, setCount] = useState("");
  const [live, setLive] = useState("");
  const [product, setProduct] = useState("");
  const [quality, setQuality] = useState("");
  const [defects, setDefects] = useState("");

  // расчёт с бэка
  const [preview, setPreview] = useState<Preview | null>(null);
  const [previewError, setPreviewError] = useState("");

  // ошибки и отправка
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);

  /* Справочник качества и партии в статусе «Убой» без записи убоя */
  useEffect(() => {
    let cancelled = false;

    (async () => {
      try {
        const [meta, rows] = await Promise.all([
          fetchMeta(),
          fetchBatches({ status: "SLAUGHTER" }),
        ]);

        // GET slaughter-result: 204 (null) = записи ещё нет
        const hasResult = await Promise.all(
          rows.map((b) =>
            http<unknown>(`/api/batches/${b.id}/slaughter-result`)
              .then((r) => r !== null)
              .catch(() => false),
          ),
        );
        if (cancelled) return;

        const free = rows.filter((_, i) => !hasResult[i]);
        setBatches(free);
        setQualities(meta.qualityResults);
        setQuality(
          (
            meta.qualityResults.find((q) => q.code === "COMPLIANT") ??
            meta.qualityResults[0]
          )?.code ?? "",
        );

        if (presetId && !free.some((b) => String(b.id) === presetId)) {
          setBatchId("");
          setNotice(
            "Для выбранной партии нельзя внести данные убоя: она не в статусе «Убой» или запись уже есть.",
          );
        }
        setLoaded(true);
      } catch (err) {
        if (cancelled) return;
        setLoadError(
          err instanceof ApiError ? err.message : "Не удалось загрузить данные",
        );
        setLoaded(true);
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [presetId]);

  /* Предпросмотр сохранности и выхода: запрос к бэкенду с задержкой 400 мс */
  useEffect(() => {
    const c = num(count);
    const l = num(live);
    const p = num(product);
    if (
      !batchId ||
      !Number.isFinite(c) ||
      !Number.isFinite(l) ||
      l <= 0 ||
      !Number.isFinite(p) ||
      p < 0
    ) {
      setPreview(null);
      setPreviewError("");
      return;
    }

    let cancelled = false;
    const timer = setTimeout(() => {
      const qs = new URLSearchParams({
        actualCount: String(c),
        finalLiveWeight: String(l),
        productOutputWeight: String(p),
      });
      http<unknown>(`/api/batches/${batchId}/slaughter-result/preview?${qs}`)
        .then((raw) => {
          if (cancelled) return;
          setPreview(toPreview(raw));
          setPreviewError("");
        })
        .catch((err) => {
          if (cancelled) return;
          setPreview(null);
          // например: продукция больше живой массы
          setPreviewError(
            err instanceof ApiError ? err.message : "Не удалось рассчитать",
          );
        });
    }, 400);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [batchId, count, live, product]);

  const validate = () => {
    const e: Record<string, string> = {};
    if (!batchId) e.batch = "Выберите партию";
    if (!date) e.date = "Укажите дату убоя";
    else if (date > todayLocal()) e.date = "Дата не может быть в будущем";
    if (count === "" || !Number.isFinite(num(count)) || num(count) < 0)
      e.count = "Введите количество голов";
    if (live === "" || !Number.isFinite(num(live)) || num(live) <= 0)
      e.live = "Введите массу больше 0";
    if (product === "" || !Number.isFinite(num(product)) || num(product) < 0)
      e.product = "Введите массу продукции";
    if (!quality) e.quality = "Выберите результат контроля";
    return e;
  };

  const handleSubmit = async (ev: FormEvent) => {
    ev.preventDefault();
    if (saving) return;

    const local = validate();
    setErrors(local);
    if (Object.keys(local).length > 0) {
      setFormError("Проверьте выделенные поля");
      return;
    }
    setFormError("");

    const body = buildBody({
      date,
      count: Number(count),
      liveKg: num(live),
      productKg: num(product),
      defects: defects === "" ? undefined : Number(defects),
      quality,
    });
    console.log(`POST /api/batches/${batchId}/slaughter-result`, body);

    setSaving(true);
    try {
      await http(`/api/batches/${batchId}/slaughter-result`, {
        method: "POST",
        body,
      });
      // в паспорте QC может перевести партию в «Закрыта»
      navigate(`/batches/${batchId}`);
    } catch (err) {
      setSaving(false);
      if (!(err instanceof ApiError)) {
        setFormError("Не удалось сохранить данные убоя");
        return;
      }
      if (err.status === 422) {
        console.log("fieldErrors от бэка:", err.fieldErrors);
        const mapped: Record<string, string> = {};
        for (const [k, msg] of Object.entries(err.fieldErrors)) {
          mapped[FIELD_ALIAS[k] ?? k] = msg;
        }
        setErrors(mapped);
      }
      // 409: запись уже есть, статус не «Убой» и т. п.
      setFormError(`${err.message} (код ${err.status})`);
    }
  };

  const reset = () => {
    setBatchId("");
    setDate(todayLocal());
    setCount("");
    setLive("");
    setProduct("");
    setDefects("");
    setErrors({});
    setFormError("");
  };

  const otherErrors = Object.entries(errors).filter(
    ([k]) => !SHOWN.includes(k),
  );
  const cls = (key: string) => (errors[key] ? "sl-invalid" : undefined);

  return (
    <div className="sl-shell">
      <Sidebar />
      <main className="sl-main">
        <h1 className="sl-title">Убой и контроль качества</h1>
        <p className="sl-sub">
          Доступно только для партий в статусе «Убой». Для партии допускается
          одна запись.
        </p>

        {notice && (
          <div className="sl-notice" role="status">
            {notice}
          </div>
        )}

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

        <form className="sl-form" onSubmit={handleSubmit} noValidate>
          <div className="sl-card">
            <div className="sl-grid">
              <Field id="batch" label="Партия" error={errors.batch} full>
                <select
                  id="batch"
                  className={cls("batch")}
                  value={batchId}
                  onChange={(e) => setBatchId(e.target.value)}
                >
                  <option value="">Выберите партию…</option>
                  {batches.map((b) => (
                    <option key={b.id} value={b.id}>
                      {b.number}
                    </option>
                  ))}
                </select>
                {loaded && !loadError && batches.length === 0 && (
                  <span className="field__hint">
                    Нет партий в статусе «Убой» без данных убоя.
                  </span>
                )}
              </Field>

              <Field id="date" label="Дата убоя" error={errors.date}>
                <input
                  id="date"
                  type="date"
                  className={cls("date")}
                  value={date}
                  max={todayLocal()}
                  onChange={(e) => setDate(e.target.value)}
                />
              </Field>

              <Field
                id="count"
                label="Фактическое количество голов"
                error={errors.count}
              >
                <input
                  id="count"
                  inputMode="numeric"
                  className={cls("count")}
                  value={count}
                  onChange={(e) => setCount(e.target.value.replace(/\D/g, ""))}
                />
              </Field>

              <Field
                id="live"
                label="Суммарная живая масса, кг"
                error={errors.live}
              >
                <input
                  id="live"
                  inputMode="decimal"
                  className={cls("live")}
                  value={live}
                  onChange={(e) => setLive(e.target.value)}
                />
              </Field>

              <Field
                id="product"
                label="Масса готовой продукции, кг"
                error={errors.product}
              >
                <input
                  id="product"
                  inputMode="decimal"
                  className={cls("product")}
                  value={product}
                  onChange={(e) => setProduct(e.target.value)}
                />
              </Field>

              <Field
                id="quality"
                label="Результат контроля качества"
                error={errors.quality}
              >
                <select
                  id="quality"
                  className={cls("quality")}
                  value={quality}
                  onChange={(e) => setQuality(e.target.value)}
                >
                  {qualities.map((q) => (
                    <option key={q.code} value={q.code}>
                      {q.label}
                    </option>
                  ))}
                </select>
              </Field>

              <Field
                id="defects"
                label="Количество дефектов"
                error={errors.defects}
                optional
              >
                <input
                  id="defects"
                  inputMode="numeric"
                  className={cls("defects")}
                  value={defects}
                  onChange={(e) =>
                    setDefects(e.target.value.replace(/\D/g, ""))
                  }
                />
              </Field>
            </div>

            <div className="sl-calc">
              <div>
                <span className="sl-calc__label">Сохранность поголовья</span>
                <strong className="sl-calc__value">
                  {preview?.survival != null ? pct(preview.survival) : "—"}
                </strong>
              </div>
              <div>
                <span className="sl-calc__label">Выход продукции</span>
                <strong className="sl-calc__value">
                  {preview?.yieldPct != null ? pct(preview.yieldPct) : "—"}
                </strong>
              </div>
            </div>

            {previewError && <div className="sl-error">{previewError}</div>}
          </div>

          <div className="sl-actions">
            <button type="button" className="btn-secondary" onClick={reset}>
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

export default Slaughter;
