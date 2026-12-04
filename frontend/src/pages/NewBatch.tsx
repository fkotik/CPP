import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { useNavigate } from "react-router-dom";
import Sidebar from "../components/Sidebar";
import { ApiError, http } from "../api/http";
import { fetchHouses, fetchMeta } from "../api/batches";
import type { House, Option } from "../api/batches";
import "./Batches.css";

/* Справочника поставщиков в API нет: значение уходит строкой */
const SOURCES = ["Инкубатор № 1", "Инкубатор № 2", "Сторонний поставщик"];

const today = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(
    d.getDate(),
  ).padStart(2, "0")}`;
};

/** "2,6" или "2.6" → число (кг) */
const parseKg = (s: string) => parseFloat(s.trim().replace(",", "."));

/* Имена полей тела POST /api/batches. sourceSupplier и plannedSlaughterDate
   подтверждены ответом сервера. Имя даты посадки пока неизвестно точно,
   поэтому отправляются два варианта. */
function buildBody(v: {
  autoNumber: boolean;
  number: string;
  houseId: number;
  plantedAt: string;
  heads: number;
  cross: string;
  weightKg: number;
  source: string;
  slaughterAt: string;
}) {
  return {
    autoNumber: v.autoNumber,
    number: v.autoNumber ? undefined : v.number.trim(),
    crossBreed: v.cross,
    houseId: v.houseId,
    initialCount: v.heads,
    plantingDate: v.plantedAt,
    plantedAt: v.plantedAt,
    plannedWeight: Math.round(v.weightKg * 1000), // кг → граммы
    sourceSupplier: v.source,
    plannedSlaughterDate: v.slaughterAt,
  };
}

/* Ключи fieldErrors от бэка → ключи полей формы */
const FIELD_ALIAS: Record<string, string> = {
  number: "number",
  houseId: "house",
  house: "house",
  plantedDate: "plantedAt",
  plantingDate: "plantedAt",
  plantedAt: "plantedAt",
  initialCount: "heads",
  headCount: "heads",
  crossBreed: "cross",
  cross: "cross",
  crossBreedCode: "cross",
  plannedWeight: "weight",
  plannedFinalWeight: "weight",
  plannedWeightGrams: "weight",
  sourceSupplier: "source",
  plannedSlaughterDate: "slaughterAt",
};

const SHOWN = [
  "number",
  "house",
  "plantedAt",
  "heads",
  "cross",
  "weight",
  "source",
  "slaughterAt",
];

function NewBatch() {
  const navigate = useNavigate();

  // справочники
  const [houses, setHouses] = useState<House[]>([]);
  const [crosses, setCrosses] = useState<Option[]>([]);
  const [loadError, setLoadError] = useState("");

  // поля формы
  const [autoNumber, setAutoNumber] = useState(true);
  const [number, setNumber] = useState("");
  const [houseId, setHouseId] = useState("");
  const [plantedAt, setPlantedAt] = useState(today());
  const [heads, setHeads] = useState("");
  const [source, setSource] = useState("");
  const [cross, setCross] = useState("");
  const [weight, setWeight] = useState("");
  const [slaughterAt, setSlaughterAt] = useState("");

  // ошибки и отправка
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let cancelled = false;
    Promise.all([fetchHouses(), fetchMeta()])
      .then(([h, m]) => {
        if (cancelled) return;
        setHouses(h);
        setCrosses(m.crossBreeds);
      })
      .catch((e) => {
        if (!cancelled)
          setLoadError(
            e instanceof ApiError
              ? e.message
              : "Не удалось загрузить справочники",
          );
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const house = houses.find((h) => String(h.id) === houseId);

  const validate = () => {
    const e: Record<string, string> = {};
    if (!autoNumber && !number.trim()) e.number = "Введите номер партии";
    if (!houseId) e.house = "Выберите птичник";
    if (!plantedAt) e.plantedAt = "Укажите дату посадки";

    const n = Number(heads);
    if (!heads || !Number.isInteger(n) || n < 1) {
      e.heads = "Введите целое число больше 0";
    } else if (house && house.capacity > 0 && n > house.capacity) {
      e.heads = `Больше вместимости птичника (${house.capacity.toLocaleString("ru-RU")})`;
    }

    if (!source) e.source = "Выберите источник поставки";
    if (!cross) e.cross = "Выберите кросс";

    const w = parseKg(weight);
    if (!weight.trim() || isNaN(w) || w <= 0)
      e.weight = "Введите массу больше 0";

    if (!slaughterAt) e.slaughterAt = "Укажите плановую дату убоя";
    else if (plantedAt && slaughterAt < plantedAt)
      e.slaughterAt = "Дата убоя раньше даты посадки";
    return e;
  };

  const handleSubmit = async (ev: FormEvent<HTMLFormElement>) => {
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
      autoNumber,
      number,
      houseId: Number(houseId),
      plantedAt,
      heads: Number(heads),
      cross,
      weightKg: parseKg(weight),
      source,
      slaughterAt,
    });
    console.log("POST /api/batches", body);

    setSaving(true);
    try {
      const created = await http<{ id?: number } | null>("/api/batches", {
        method: "POST",
        body,
      });
      navigate(created?.id ? `/batches/${created.id}` : "/batches");
    } catch (e) {
      setSaving(false);
      if (!(e instanceof ApiError)) {
        setFormError("Не удалось создать партию");
        return;
      }
      if (e.status === 422) {
        console.log("fieldErrors от бэка:", e.fieldErrors);
        const mapped: Record<string, string> = {};
        for (const [k, msg] of Object.entries(e.fieldErrors)) {
          mapped[FIELD_ALIAS[k] ?? k] = msg;
        }
        setErrors(mapped);
      }
      setFormError(`${e.message} (код ${e.status})`);
    }
  };

  const otherErrors = Object.entries(errors).filter(
    ([k]) => !SHOWN.includes(k),
  );
  const fieldErr = (key: string) =>
    errors[key] ? <div className="field__error">{errors[key]}</div> : null;
  const bad = (key: string) => (errors[key] ? "is-invalid" : undefined);

  return (
    <div className="page">
      <Sidebar />

      <main className="content">
        <header className="content__header">
          <div>
            <h1>Новая партия</h1>
            <p>Паспорт рождения партии. Все поля обязательны.</p>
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

        <form id="new-batch-form" onSubmit={handleSubmit} noValidate>
          <section className="form-card">
            <div className="form-grid">
              {/* Номер партии */}
              <div className="field">
                <label htmlFor="number">
                  Номер партии <span className="req">*</span>
                </label>
                <input
                  id="number"
                  className={bad("number")}
                  value={autoNumber ? "" : number}
                  placeholder={autoNumber ? "Б-год-NNN" : "Введите номер"}
                  onChange={(e) => setNumber(e.target.value)}
                  disabled={autoNumber}
                />
                {autoNumber && (
                  <span className="field__hint">
                    Присваивается автоматически при создании
                  </span>
                )}
                {fieldErr("number")}
              </div>

              <label className="check">
                <input
                  type="checkbox"
                  checked={autoNumber}
                  onChange={(e) => setAutoNumber(e.target.checked)}
                />
                Сформировать номер автоматически
              </label>

              {/* Птичник и дата посадки */}
              <div className="field">
                <label htmlFor="house">
                  Птичник / цех <span className="req">*</span>
                </label>
                <select
                  id="house"
                  className={bad("house")}
                  value={houseId}
                  onChange={(e) => setHouseId(e.target.value)}
                >
                  <option value="" disabled>
                    Выберите...
                  </option>
                  {houses.map((h) => (
                    <option key={h.id} value={h.id}>
                      {h.name}
                    </option>
                  ))}
                </select>
                {fieldErr("house")}
              </div>

              <div className="field">
                <label htmlFor="plantedAt">
                  Дата посадки <span className="req">*</span>
                </label>
                <input
                  id="plantedAt"
                  type="date"
                  className={bad("plantedAt")}
                  value={plantedAt}
                  onChange={(e) => setPlantedAt(e.target.value)}
                />
                {fieldErr("plantedAt")}
              </div>

              {/* Количество голов и источник поставки */}
              <div className="field">
                <label htmlFor="heads">
                  Количество голов при посадке <span className="req">*</span>
                </label>
                <input
                  id="heads"
                  type="number"
                  min={1}
                  max={house && house.capacity > 0 ? house.capacity : undefined}
                  className={bad("heads")}
                  placeholder="28000"
                  value={heads}
                  onChange={(e) => setHeads(e.target.value)}
                />
                {house && house.capacity > 0 && (
                  <span className="field__hint">
                    Вместимость: {house.capacity.toLocaleString("ru-RU")}
                  </span>
                )}
                {fieldErr("heads")}
              </div>

              <div className="field">
                <label htmlFor="source">
                  Источник поставки <span className="req">*</span>
                </label>
                <select
                  id="source"
                  className={bad("source")}
                  value={source}
                  onChange={(e) => setSource(e.target.value)}
                >
                  <option value="" disabled>
                    Выберите...
                  </option>
                  {SOURCES.map((s) => (
                    <option key={s} value={s}>
                      {s}
                    </option>
                  ))}
                </select>
                {fieldErr("source")}
              </div>

              {/* Кросс и плановая масса */}
              <div className="field">
                <label htmlFor="cross">
                  Порода / кросс <span className="req">*</span>
                </label>
                <select
                  id="cross"
                  className={bad("cross")}
                  value={cross}
                  onChange={(e) => setCross(e.target.value)}
                >
                  <option value="" disabled>
                    Выберите...
                  </option>
                  {crosses.map((c) => (
                    <option key={c.code} value={c.code}>
                      {c.label}
                    </option>
                  ))}
                </select>
                {fieldErr("cross")}
              </div>

              <div className="field">
                <label htmlFor="weight">
                  Плановая конечная масса, кг <span className="req">*</span>
                </label>
                <input
                  id="weight"
                  inputMode="decimal"
                  className={bad("weight")}
                  placeholder="2,6"
                  value={weight}
                  onChange={(e) => setWeight(e.target.value)}
                />
                {fieldErr("weight")}
              </div>

              {/* Плановая дата убоя */}
              <div className="field field--wide">
                <label htmlFor="slaughterAt">
                  Плановая дата убоя <span className="req">*</span>
                </label>
                <input
                  id="slaughterAt"
                  type="date"
                  className={bad("slaughterAt")}
                  value={slaughterAt}
                  min={plantedAt}
                  onChange={(e) => setSlaughterAt(e.target.value)}
                />
                {fieldErr("slaughterAt")}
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
              {saving ? "Создание…" : "Создать"}
            </button>
          </div>
        </form>
      </main>
    </div>
  );
}

export default NewBatch;
