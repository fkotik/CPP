import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { Link } from "react-router-dom";
import { Download } from "lucide-react";
import Sidebar from "../components/Sidebar";
import { ApiError, http } from "../api/http";
import "./Batches.css";
import "./Reports.css";

/* Знаков после запятой у процентов. Бэк отдаёт 2 знака (96.00),
   в макете был 1 знак: поменяйте число, если нужно как в макете. */
const PCT_DIGITS = 2;

type Rec = Record<string, unknown>;
const rec = (v: unknown): Rec => (v && typeof v === "object" ? (v as Rec) : {});

const pick = (...vals: unknown[]): number | null => {
  for (const v of vals) {
    if (typeof v === "number" && Number.isFinite(v)) return v;
    if (typeof v === "string" && v.trim() !== "" && Number.isFinite(Number(v)))
      return Number(v);
  }
  return null;
};

const text = (...vals: unknown[]): string => {
  for (const v of vals) {
    if (typeof v === "string" && v !== "") return v;
    if (typeof v === "number") return String(v);
    if (v && typeof v === "object") {
      const o = v as Rec;
      for (const k of ["name", "label", "title"]) {
        if (typeof o[k] === "string" && o[k] !== "") return o[k] as string;
      }
    }
  }
  return "";
};

/* ---------- Ответ GET /api/reports/summary ---------- */
interface Row {
  id: number | null;
  number: string;
  house: string;
  closedDate: string; // yyyy-MM-dd
  survival: number | null; // %
  avgGain: number | null; // г/сут
  fcr: number | null;
  yieldPercent: number | null; // %
}

interface Totals {
  count: number | null;
  survival: number | null;
  avgGain: number | null;
  fcr: number | null;
}

interface Report {
  rows: Row[];
  totals: Totals;
  fcrNote: string;
}

function toRow(raw: unknown): Row {
  const r = rec(raw);
  return {
    id: pick(r.batchId, r.id),
    number: text(r.number, r.batchNumber),
    house: text(r.houseName, r.house),
    closedDate: text(r.closedDate, r.closedAt, r.closed).slice(0, 10),
    survival: pick(r.survivalPercent, r.survival),
    avgGain: pick(
      r.avgDailyGain,
      r.averageDailyGain,
      r.avgDailyGainGrams,
      r.avgGain,
      r.dailyGain,
    ),
    fcr: pick(r.fcr, r.feedConversionRatio),
    yieldPercent: pick(
      r.productYieldPercent,
      r.yieldPercent,
      r.outputYieldPercent,
      r.yield,
    ),
  };
}

function toReport(raw: unknown): Report {
  const r = rec(raw);
  const list = Array.isArray(raw)
    ? raw
    : Array.isArray(r.rows)
      ? (r.rows as unknown[])
      : Array.isArray(r.items)
        ? (r.items as unknown[])
        : [];
  const rows = list.map(toRow);

  // итоги: отдельный объект или поля на верхнем уровне
  const t = rec(r.totals ?? r.summary ?? r.total);
  const src = Object.keys(t).length > 0 ? t : r;

  return {
    rows,
    totals: {
      count: pick(
        src.batchCount,
        src.batchesCount,
        src.count,
        src.totalBatches,
      ),
      survival: pick(
        src.avgSurvivalPercent,
        src.averageSurvivalPercent,
        src.avgSurvival,
        src.survivalPercent,
      ),
      avgGain: pick(
        src.avgDailyGain,
        src.averageDailyGain,
        src.avgDailyGainGrams,
        src.avgGain,
      ),
      fcr: pick(src.avgFcr, src.averageFcr, src.fcr),
    },
    fcrNote: text(r.fcrNote, t.fcrNote),
  };
}

/* ---------- форматирование ---------- */
function iso(d: Date): string {
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${d.getFullYear()}-${m}-${day}`;
}

function monthsAgo(n: number): string {
  const d = new Date();
  d.setMonth(d.getMonth() - n);
  return iso(d);
}

function fmtDate(s: string): string {
  if (!s) return "—";
  const [y, m, d] = s.split("-");
  return `${d}.${m}.${y}`;
}

function fmt(value: number | null, digits: number): string {
  if (value === null) return "—";
  return value.toLocaleString("ru-RU", {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  });
}

const fmtPct = (v: number | null) =>
  v === null ? "—" : `${fmt(v, PCT_DIGITS)} %`;

function Reports() {
  const [from, setFrom] = useState(monthsAgo(3));
  const [to, setTo] = useState(iso(new Date()));
  const [applied, setApplied] = useState({ from, to });
  const [error, setError] = useState("");

  const [report, setReport] = useState<Report | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");

  /* Отчёт: перезапрашивается при каждом «Сформировать» */
  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setLoadError("");

    const qs = new URLSearchParams({ from: applied.from, to: applied.to });
    http<unknown>(`/api/reports/summary?${qs}`)
      .then((raw) => {
        if (cancelled) return;
        setReport(toReport(raw));
        setLoading(false);
      })
      .catch((err) => {
        if (cancelled) return;
        setReport(null);
        setLoadError(
          err instanceof ApiError ? err.message : "Не удалось загрузить отчёт",
        );
        setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [applied]);

  const onSubmit = (ev: FormEvent) => {
    ev.preventDefault();
    if (!from || !to) {
      setError("Укажите обе даты");
      return;
    }
    if (from > to) {
      setError("Дата «с» не может быть позже даты «по»");
      return;
    }
    setError("");
    setApplied({ from, to });
  };

  const rows = report?.rows ?? [];
  const totals = report?.totals;

  // CSV отдаёт бэкенд, обычная ссылка (cookie сессии уходит сама)
  const exportHref = `/api/reports/summary/export?from=${applied.from}&to=${applied.to}`;

  return (
    <div className="rp-shell">
      <Sidebar />
      <main className="rp-main">
        <h1 className="rp-title">Сводный отчёт</h1>
        <p className="rp-sub">
          Сохранность, средний привес и конверсия корма (FCR) по партиям,
          закрытым за период.
        </p>

        <form className="rp-filter" onSubmit={onSubmit} noValidate>
          <div className="field">
            <label htmlFor="from">Закрыта с</label>
            <input
              id="from"
              type="date"
              value={from}
              max={to || undefined}
              onChange={(e) => setFrom(e.target.value)}
            />
          </div>
          <div className="field">
            <label htmlFor="to">Закрыта по</label>
            <input
              id="to"
              type="date"
              value={to}
              min={from || undefined}
              onChange={(e) => setTo(e.target.value)}
            />
          </div>

          <div className="rp-filter__actions">
            <button type="submit" className="btn-primary" disabled={loading}>
              {loading ? "Загрузка…" : "Сформировать"}
            </button>
            <a className="btn-secondary" href={exportHref}>
              <Download size={14} />
              Экспорт CSV
            </a>
          </div>

          {error && <div className="rp-error">{error}</div>}
        </form>

        {loadError && (
          <div className="form-alert" role="alert">
            {loadError}
          </div>
        )}

        <div className="rp-cards">
          <div className="rp-card">
            <span className="rp-card__label">Партий в отчёте</span>
            <strong className="rp-card__value">
              {totals ? (totals.count ?? rows.length) : "—"}
            </strong>
          </div>
          <div className="rp-card">
            <span className="rp-card__label">Ср. сохранность</span>
            <strong className="rp-card__value">
              {fmtPct(totals?.survival ?? null)}
            </strong>
          </div>
          <div className="rp-card">
            <span className="rp-card__label">Ср. привес</span>
            <strong className="rp-card__value">
              {totals?.avgGain != null
                ? `${fmt(totals.avgGain, 2)} г/сут`
                : "—"}
            </strong>
          </div>
          <div className="rp-card">
            <span className="rp-card__label">Ср. FCR</span>
            <strong className="rp-card__value">
              {fmt(totals?.fcr ?? null, 2)}
            </strong>
          </div>
        </div>

        {report?.fcrNote && <p className="rp-sub">{report.fcrNote}</p>}

        <div className="rp-table-card">
          <table className="rp-table">
            <thead>
              <tr>
                <th>Партия</th>
                <th>Птичник</th>
                <th>Закрыта</th>
                <th className="num">Сохранность</th>
                <th className="num">Привес, г/сут</th>
                <th className="num">FCR</th>
                <th className="num">Выход</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((r, i) => (
                <tr key={r.id ?? `${r.number}-${i}`}>
                  <td className="rp-number">
                    {r.id !== null ? (
                      <Link to={`/batches/${r.id}`}>{r.number}</Link>
                    ) : (
                      r.number
                    )}
                  </td>
                  <td>{r.house || "—"}</td>
                  <td>{fmtDate(r.closedDate)}</td>
                  <td className="num">{fmtPct(r.survival)}</td>
                  <td className="num">{fmt(r.avgGain, 2)}</td>
                  <td className="num">{fmt(r.fcr, 2)}</td>
                  <td className="num">{fmtPct(r.yieldPercent)}</td>
                </tr>
              ))}
              {loading && rows.length === 0 && (
                <tr>
                  <td colSpan={7} className="rp-empty">
                    Загрузка…
                  </td>
                </tr>
              )}
              {!loading && !loadError && rows.length === 0 && (
                <tr>
                  <td colSpan={7} className="rp-empty">
                    Нет закрытых партий за выбранный период
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </main>
    </div>
  );
}

export default Reports;
