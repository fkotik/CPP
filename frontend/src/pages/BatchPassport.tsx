import { useEffect, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import type { LucideIcon } from "lucide-react";
import {
  ArrowLeft,
  ArrowRight,
  Check,
  Scale,
  Activity,
  AlertTriangle,
  Syringe,
  ClipboardCheck,
  Radio,
  User,
  Lock,
} from "lucide-react";
import Sidebar from "../components/Sidebar";
import { ApiError, http } from "../api/http";
import { fetchMeta } from "../api/batches";
import type { Meta, Option } from "../api/batches";
import { useAuth } from "../auth/AuthContext";
import "./Batches.css";
import "./BatchPassport.css";

/* ---------- справочники интерфейса ---------- */
const BADGE: Record<string, string> = {
  PLANTING: "plant",
  GROWING: "grow",
  WEIGHING: "weigh",
  SLAUGHTER: "slaughter",
  CLOSED: "closed",
};

/* запасной список, пока не пришёл /api/batches/meta */
const FALLBACK_STATUSES: Option[] = [
  { code: "PLANTING", label: "Посадка" },
  { code: "GROWING", label: "Выращивание" },
  { code: "WEIGHING", label: "Взвешивание" },
  { code: "SLAUGHTER", label: "Убой" },
  { code: "CLOSED", label: "Закрыта" },
];

const KINDS: { code: string; label: string }[] = [
  { code: "ALL", label: "Все" },
  { code: "INDICATOR", label: "Показатели" },
  { code: "INCIDENT", label: "Инциденты" },
  { code: "VET", label: "Ветеринария" },
  { code: "WEIGHING", label: "Взвешивания" },
  { code: "SLAUGHTER", label: "Убой" },
];

const KIND_ICON: Record<string, LucideIcon> = {
  INDICATOR: Activity,
  INCIDENT: AlertTriangle,
  VET: Syringe,
  WEIGHING: Scale,
  SLAUGHTER: ClipboardCheck,
};

const PAGE_SIZE = 20;

/* ---------- форматирование ---------- */
const fmtNum = (n: number) => n.toLocaleString("ru-RU");
const fmtDate = (iso: string) =>
  iso ? iso.slice(0, 10).split("-").reverse().join(".") : "—";
const fmtDateTime = (iso: string) => {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleString("ru-RU", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
};
const fmtPct = (n: number) =>
  `${n > 0 ? "+" : n < 0 ? "−" : ""}${Math.abs(n).toFixed(1).replace(".", ",")} %`;

/* ---------- терпимый разбор ответов бэка ----------
   Точные имена полей в описании бэкенда не названы, поэтому
   всё разбирается в этом блоке. Если на странице «—» там, где
   должны быть данные, пришлите Response из F12 → Network. */
type Rec = Record<string, unknown>;
const rec = (v: unknown): Rec => (v && typeof v === "object" ? (v as Rec) : {});

const num = (...vals: unknown[]): number | null => {
  for (const v of vals) {
    if (typeof v === "number" && Number.isFinite(v)) return v;
    if (typeof v === "string" && v.trim() !== "" && Number.isFinite(Number(v)))
      return Number(v);
  }
  return null;
};

/** строка; для объекта берёт label / name / title */
const str = (...vals: unknown[]): string => {
  for (const v of vals) {
    if (typeof v === "string" && v !== "") return v;
    if (typeof v === "number") return String(v);
    if (v && typeof v === "object") {
      const o = v as Rec;
      for (const k of ["label", "name", "title"]) {
        if (typeof o[k] === "string" && o[k] !== "") return o[k] as string;
      }
    }
  }
  return "";
};

/** код: строка или объект { code } */
const codeOf = (...vals: unknown[]): string => {
  for (const v of vals) {
    if (typeof v === "string" && v !== "") return v;
    if (v && typeof v === "object") {
      const c = (v as Rec).code;
      if (typeof c === "string" && c !== "") return c;
    }
  }
  return "";
};

interface Detail {
  number: string;
  house: string;
  cross: string; // код или название
  statusCode: string;
  statusLabel: string;
  nextCode: string;
  nextLabel: string;
  canAdvance: boolean;
  ageDays: number | null;
  plantedDate: string;
  initialCount: number | null;
  capacity: number | null;
  plannedWeight: number | null; // граммы
}

function toDetail(raw: unknown): Detail {
  const r = rec(raw);
  const houseObj = rec(r.house);
  return {
    number: str(r.number, r.batchNumber),
    house: str(r.houseName, r.house),
    cross: str(r.crossBreedLabel, r.crossLabel, r.crossBreed, r.cross),
    statusCode: codeOf(r.status, r.statusCode),
    statusLabel: str(r.statusLabel, rec(r.status).label),
    nextCode: codeOf(r.nextStatus, r.nextStatusCode),
    nextLabel: str(r.nextStatusLabel, rec(r.nextStatus).label),
    canAdvance: r.canAdvance === true,
    ageDays: num(r.ageDays, r.age),
    plantedDate: str(r.plantedDate, r.plantingDate, r.plantedAt, r.plantDate),
    initialCount: num(r.initialCount, r.headCount),
    capacity: num(r.houseCapacity, r.capacity, houseObj.capacity),
    plannedWeight: num(
      r.plannedWeight,
      r.plannedFinalWeight,
      r.plannedWeightGrams,
    ),
  };
}

interface Summary {
  survival: number | null;
  actualCount: number | null;
  alert: boolean;
  devPct: number | null;
}

function toSummary(raw: unknown): Summary {
  const r = rec(raw);
  const lw = rec(r.latestWeighing);
  return {
    survival: num(r.survivalPercent, r.survival),
    actualCount: num(r.actualCount, r.slaughterCount),
    alert: lw.alert === true,
    devPct: num(lw.deviationPercent, lw.deviationPct, lw.deviationPercentage),
  };
}

interface PassportEvent {
  kind: string;
  id: number;
  eventTime: string;
  title: string;
  details: string;
  source: string;
  responsible: string | null;
  alert: boolean;
}

function toEvent(raw: unknown): PassportEvent {
  const r = rec(raw);
  return {
    kind: str(r.kind),
    id: num(r.id) ?? 0,
    eventTime: str(r.eventTime),
    title: str(r.title),
    details: str(r.details),
    source: str(r.source),
    responsible: str(r.responsible) || null,
    alert: r.alert === true,
  };
}

interface EventsPage {
  items: PassportEvent[];
  total: number;
}

function toEventsPage(raw: unknown): EventsPage {
  const r = rec(raw);
  const arr = Array.isArray(raw)
    ? raw
    : Array.isArray(r.items)
      ? (r.items as unknown[])
      : [];
  const items = arr.map(toEvent);
  return { items, total: num(r.total) ?? items.length };
}

function BatchPassport() {
  const { id = "" } = useParams();
  const { user } = useAuth();
  const role = user?.role;

  const [meta, setMeta] = useState<Meta | null>(null);
  const [detail, setDetail] = useState<Detail | null>(null);
  const [summary, setSummary] = useState<Summary | null>(null);
  const [loadError, setLoadError] = useState("");
  const [loading, setLoading] = useState(true);

  const [kind, setKind] = useState("ALL");
  const [events, setEvents] = useState<PassportEvent[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [eventsLoading, setEventsLoading] = useState(true);
  const [moreLoading, setMoreLoading] = useState(false);
  const [eventsError, setEventsError] = useState("");

  const [advancing, setAdvancing] = useState(false);
  const [actionError, setActionError] = useState("");
  const [reloadKey, setReloadKey] = useState(0);

  // чтобы устаревший ответ «Показать ещё» не попал в новый список
  const token = useRef(0);

  /* Справочники (подписи статусов и кроссов) */
  useEffect(() => {
    let cancelled = false;
    fetchMeta()
      .then((m) => {
        if (!cancelled) setMeta(m);
      })
      .catch(() => {
        /* без справочников работают запасные подписи */
      });
    return () => {
      cancelled = true;
    };
  }, []);

  /* Карточка партии и сводка */
  useEffect(() => {
    let cancelled = false;
    setLoadError("");
    Promise.all([
      http<unknown>(`/api/batches/${id}`),
      http<unknown>(`/api/batches/${id}/summary`).catch(() => null),
    ])
      .then(([d, s]) => {
        if (cancelled) return;
        setDetail(toDetail(d));
        setSummary(s ? toSummary(s) : null);
        setLoading(false);
      })
      .catch((err) => {
        if (cancelled) return;
        setLoadError(
          err instanceof ApiError ? err.message : "Не удалось загрузить партию",
        );
        setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [id, reloadKey]);

  /* История событий: первая страница, фильтр уходит на сервер */
  useEffect(() => {
    let cancelled = false;
    const my = ++token.current;
    setEventsLoading(true);
    setEventsError("");

    const qs = new URLSearchParams({ page: "0", size: String(PAGE_SIZE) });
    if (kind !== "ALL") qs.set("kind", kind);

    http<unknown>(`/api/batches/${id}/events?${qs}`)
      .then((raw) => {
        if (cancelled || my !== token.current) return;
        const p = toEventsPage(raw);
        setEvents(p.items);
        setTotal(p.total);
        setPage(0);
        setEventsLoading(false);
      })
      .catch((err) => {
        if (cancelled) return;
        setEvents([]);
        setTotal(0);
        setEventsError(
          err instanceof ApiError
            ? err.message
            : "Не удалось загрузить события",
        );
        setEventsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [id, kind, reloadKey]);

  const loadMore = async () => {
    const my = token.current;
    const nextPage = page + 1;
    setMoreLoading(true);
    setEventsError("");
    try {
      const qs = new URLSearchParams({
        page: String(nextPage),
        size: String(PAGE_SIZE),
      });
      if (kind !== "ALL") qs.set("kind", kind);
      const raw = await http<unknown>(`/api/batches/${id}/events?${qs}`);
      if (my !== token.current) return;
      const p = toEventsPage(raw);
      setEvents((prev) => [...prev, ...p.items]);
      setTotal(p.total);
      setPage(nextPage);
    } catch (err) {
      setEventsError(
        err instanceof ApiError ? err.message : "Не удалось загрузить события",
      );
    } finally {
      setMoreLoading(false);
    }
  };

  const handleAdvance = async () => {
    if (advancing) return;
    setAdvancing(true);
    setActionError("");
    try {
      await http(`/api/batches/${id}/advance`, { method: "POST" });
      setReloadKey((k) => k + 1); // перезапросить карточку, сводку и события
    } catch (err) {
      // например, 409: закрытие партии без данных убоя
      setActionError(
        err instanceof ApiError ? err.message : "Не удалось перевести партию",
      );
    } finally {
      setAdvancing(false);
    }
  };

  /* ---------- состояния загрузки ---------- */
  if (loading) {
    return (
      <div className="page">
        <Sidebar />
        <main className="content passport">
          <p className="events__empty">Загрузка…</p>
        </main>
      </div>
    );
  }

  if (loadError || !detail) {
    return (
      <div className="page">
        <Sidebar />
        <main className="content passport">
          <Link to="/batches" className="back-link">
            <ArrowLeft size={14} />К списку партий
          </Link>
          <div className="form-alert" role="alert">
            {loadError || "Партия не найдена"}
          </div>
        </main>
      </div>
    );
  }

  /* ---------- производные значения ---------- */
  const statuses =
    meta && meta.statuses.length > 0 ? meta.statuses : FALLBACK_STATUSES;
  const current = statuses.findIndex((s) => s.code === detail.statusCode);
  const currentLabel =
    statuses[current]?.label || detail.statusLabel || detail.statusCode;
  const nextLabel =
    statuses.find((s) => s.code === detail.nextCode)?.label ||
    detail.nextLabel ||
    detail.nextCode;
  const crossLabel =
    meta?.crossBreeds.find((c) => c.code === detail.cross)?.label ||
    detail.cross;

  const status = detail.statusCode;
  const canAdvance = detail.canAdvance && Boolean(nextLabel);
  const canWeigh =
    role === "TECHNOLOGIST" && (status === "GROWING" || status === "WEIGHING");
  const canSlaughter = role === "QC" && status === "SLAUGHTER";
  const canVet = role === "VET" && status !== "CLOSED";

  const survival = summary?.survival ?? null;

  return (
    <div className="page">
      <Sidebar />

      <main className="content passport">
        <Link to="/batches" className="back-link">
          <ArrowLeft size={14} />К списку партий
        </Link>

        <header className="content__header">
          <div>
            <h1>Партия {detail.number}</h1>
            <p>{[detail.house, crossLabel].filter(Boolean).join(" · ")}</p>
          </div>
          <span className={`badge badge--${BADGE[status] ?? "closed"}`}>
            {currentLabel}
          </span>
        </header>

        {actionError && (
          <div className="form-alert" role="alert">
            {actionError}
          </div>
        )}

        {/* Степпер и действия */}
        <section className="pass-card">
          <ol className="stepper">
            {statuses.map((s, i) => {
              const state =
                i < current ? "done" : i === current ? "current" : "todo";
              return (
                <li key={s.code} className={`step step--${state}`}>
                  <span className="step__dot">
                    {state === "done" ? <Check size={14} /> : i + 1}
                  </span>
                  <span className="step__label">{s.label}</span>
                </li>
              );
            })}
          </ol>

          <div className="pass-actions">
            {canAdvance && (
              <button
                type="button"
                className="btn-primary"
                onClick={handleAdvance}
                disabled={advancing}
              >
                {advancing ? "Перевод…" : `Перевести в «${nextLabel}»`}
                {!advancing && <ArrowRight size={16} />}
              </button>
            )}
            {canWeigh && (
              <Link to={`/weighing?batch=${id}`} className="btn-secondary">
                <Scale size={16} />
                Взвешивание
              </Link>
            )}
            {canSlaughter && (
              <Link to={`/slaughter?batch=${id}`} className="btn-secondary">
                <ClipboardCheck size={16} />
                Внести данные убоя
              </Link>
            )}
            {canVet && (
              <Link to={`/vet?batch=${id}`} className="btn-secondary">
                <Syringe size={16} />
                Ветзапись
              </Link>
            )}
          </div>
        </section>

        {/* Сводка */}
        <section className="stats">
          <div className="stat">
            <div className="stat__label">Возраст</div>
            <div className="stat__value">
              {detail.ageDays !== null ? `${detail.ageDays} сут.` : "—"}
            </div>
            <div className="stat__sub">
              Посадка {fmtDate(detail.plantedDate)}
            </div>
          </div>
          <div className="stat">
            <div className="stat__label">Поголовье при посадке</div>
            <div className="stat__value">
              {detail.initialCount !== null ? fmtNum(detail.initialCount) : "—"}
            </div>
            <div className="stat__sub">
              {detail.capacity !== null
                ? `Вместимость ${fmtNum(detail.capacity)}`
                : " "}
            </div>
          </div>
          <div className="stat">
            <div className="stat__label">Плановая масса</div>
            <div className="stat__value">
              {detail.plannedWeight !== null
                ? `${fmtNum(detail.plannedWeight)} г`
                : "—"}
            </div>
            <div className="stat__sub">
              {detail.plannedWeight !== null
                ? `≈ ${(detail.plannedWeight / 1000).toLocaleString("ru-RU")} кг`
                : " "}
            </div>
          </div>
          <div className="stat">
            <div className="stat__label">Сохранность</div>
            <div className="stat__value">
              {survival === null
                ? "—"
                : `${survival.toFixed(2).replace(".", ",")} %`}
            </div>
            <div className="stat__sub">
              {survival === null
                ? "Появится после убоя"
                : summary?.actualCount != null
                  ? `На убое ${fmtNum(summary.actualCount)} гол.`
                  : "По итогам убоя"}
            </div>
          </div>
        </section>

        {/* Баннер отклонения */}
        {summary?.alert && (
          <div className="pass-alert">
            {summary.devPct !== null
              ? `Последнее взвешивание: отклонение от плана ${fmtPct(
                  summary.devPct,
                )} превышает порог ±5 %.`
              : "Последнее взвешивание: отклонение от плана превышает порог ±5 %."}
          </div>
        )}

        {/* История событий */}
        <section className="pass-card">
          <h2 className="pass-card__title">История событий</h2>
          <p className="pass-card__sub">
            Сортировка по времени события, новые сверху
          </p>

          <div className="filter-chips">
            {KINDS.map((k) => (
              <button
                key={k.code}
                type="button"
                className={`filter-chip${kind === k.code ? " is-active" : ""}`}
                onClick={() => setKind(k.code)}
              >
                {k.label}
              </button>
            ))}
          </div>

          {eventsError && (
            <div className="form-alert" role="alert">
              {eventsError}
            </div>
          )}

          {eventsLoading ? (
            <p className="events__empty">Загрузка…</p>
          ) : events.length === 0 ? (
            <p className="events__empty">Событий нет</p>
          ) : (
            <>
              <ul className="events">
                {events.map((ev) => {
                  const Icon = KIND_ICON[ev.kind] ?? Activity;
                  const readOnly =
                    ev.kind === "INDICATOR" || ev.kind === "INCIDENT";
                  return (
                    <li
                      key={`${ev.kind}-${ev.id}`}
                      className={`event${ev.alert ? " event--alert" : ""}`}
                    >
                      <span
                        className={`event__icon event__icon--${ev.kind.toLowerCase()}`}
                      >
                        <Icon size={18} />
                      </span>
                      <div className="event__body">
                        <div className="event__title">
                          {ev.title}
                          {ev.alert && (
                            <span className="tag tag--bad">
                              {ev.kind === "WEIGHING"
                                ? "Отклонение"
                                : "Внимание"}
                            </span>
                          )}
                        </div>
                        {ev.details && (
                          <div className="event__details">{ev.details}</div>
                        )}
                        <div className="event__meta">
                          <time>{fmtDateTime(ev.eventTime)}</time>
                          {readOnly ? (
                            <span className="chip chip--system">
                              <Radio size={12} />
                              {ev.source}
                              <Lock size={11} />
                              только чтение
                            </span>
                          ) : (
                            <span className="chip">
                              <User size={12} />
                              {ev.source}
                              {ev.responsible && ` · ${ev.responsible}`}
                            </span>
                          )}
                        </div>
                      </div>
                    </li>
                  );
                })}
              </ul>

              <div className="events__more">
                <span className="events__count">
                  Показано {events.length} из {total}
                </span>
                {events.length < total && (
                  <button
                    type="button"
                    className="btn-secondary"
                    onClick={loadMore}
                    disabled={moreLoading}
                  >
                    {moreLoading ? "Загрузка…" : "Показать ещё"}
                  </button>
                )}
              </div>
            </>
          )}
        </section>
      </main>
    </div>
  );
}

export default BatchPassport;
