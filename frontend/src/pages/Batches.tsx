import { useEffect, useState } from "react";
import type { KeyboardEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { Search, Plus, ChevronRight } from "lucide-react";
import Sidebar from "../components/Sidebar";
import { ApiError } from "../api/http";
import {
  STATUS_CLASS,
  fetchBatches,
  fetchHouses,
  fetchMeta,
  fmtDate,
  fmtInt,
} from "../api/batches";
import type { BatchRow, House, Meta } from "../api/batches";
import { useAuth } from "../auth/AuthContext";
import "./Batches.css";

const SEARCH_DELAY_MS = 300;

function Batches() {
  const navigate = useNavigate();
  const { user } = useAuth();

  // создавать партии может только технолог
  const canCreate = user?.role === "TECHNOLOGIST";

  // справочники (один раз при открытии)
  const [meta, setMeta] = useState<Meta | null>(null);
  const [houses, setHouses] = useState<House[]>([]);

  // фильтры
  const [search, setSearch] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");
  const [houseId, setHouseId] = useState("");
  const [status, setStatus] = useState("");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");

  // данные
  const [rows, setRows] = useState<BatchRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  // справочники
  useEffect(() => {
    let cancelled = false;
    Promise.all([fetchMeta(), fetchHouses()])
      .then(([m, h]) => {
        if (cancelled) return;
        setMeta(m);
        setHouses(h);
      })
      .catch((err) => {
        if (!cancelled)
          setError(err instanceof ApiError ? err.message : "Ошибка загрузки");
      });
    return () => {
      cancelled = true;
    };
  }, []);

  // поиск: ждём, пока перестанут печатать
  useEffect(() => {
    const id = window.setTimeout(
      () => setDebouncedSearch(search),
      SEARCH_DELAY_MS,
    );
    return () => window.clearTimeout(id);
  }, [search]);

  // список: перезапрашиваем при смене любого фильтра
  useEffect(() => {
    let cancelled = false; // ответ старого запроса не затрёт новый
    setLoading(true);
    fetchBatches({
      search: debouncedSearch,
      houseId,
      status,
      plantedFrom: from,
      plantedTo: to,
    })
      .then((list) => {
        if (cancelled) return;
        setRows(list);
        setError("");
      })
      .catch((err) => {
        if (cancelled) return;
        setRows([]);
        setError(
          err instanceof ApiError ? err.message : "Не удалось загрузить партии",
        );
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [debouncedSearch, houseId, status, from, to]);

  const reset = () => {
    setSearch("");
    setDebouncedSearch("");
    setHouseId("");
    setStatus("");
    setFrom("");
    setTo("");
  };

  const openBatch = (id: number) => navigate(`/batches/${id}`);

  // открытие с клавиатуры: Enter или пробел на выбранной строке
  const handleRowKey = (e: KeyboardEvent<HTMLTableRowElement>, id: number) => {
    if (e.key === "Enter" || e.key === " ") {
      e.preventDefault();
      openBatch(id);
    }
  };

  // подпись статуса берём из справочника бэка, запасной вариант — из самой строки
  const statusLabel = (r: BatchRow) =>
    meta?.statuses.find((s) => s.code === r.statusCode)?.label ||
    r.statusLabel ||
    r.statusCode;

  return (
    <div className="page">
      <Sidebar />

      <main className="content">
        <header className="content__header">
          <div>
            <h1>Партии</h1>
            <p>
              Поиск и фильтрация по номеру, птичнику, периоду посадки и статусу
              жизненного цикла.
            </p>
          </div>
          {canCreate && (
            <Link to="/newbatch" className="btn-primary">
              <Plus size={16} />
              Новая партия
            </Link>
          )}
        </header>

        <section className="filters">
          <div className="filters__search">
            <Search size={16} />
            <input
              placeholder="Поиск по номеру партии, например Б-2025-014"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
          </div>

          <div className="filters__row">
            <label>
              Птичник
              <select
                value={houseId}
                onChange={(e) => setHouseId(e.target.value)}
              >
                <option value="">Все</option>
                {houses.map((h) => (
                  <option key={h.id} value={h.id}>
                    {h.name}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Статус
              <select
                value={status}
                onChange={(e) => setStatus(e.target.value)}
              >
                <option value="">Все</option>
                {meta?.statuses.map((s) => (
                  <option key={s.code} value={s.code}>
                    {s.label}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Посадка с
              <input
                type="date"
                value={from}
                max={to || undefined}
                onChange={(e) => setFrom(e.target.value)}
              />
            </label>
            <label>
              Посадка по
              <input
                type="date"
                value={to}
                min={from || undefined}
                onChange={(e) => setTo(e.target.value)}
              />
            </label>
            <button type="button" className="btn-reset" onClick={reset}>
              Сбросить
            </button>
          </div>
        </section>

        <p className="found">
          {error ? (
            <span style={{ color: "#d92d20" }}>{error}</span>
          ) : loading ? (
            "Загрузка…"
          ) : (
            `Найдено: ${rows.length}`
          )}
        </p>

        <section className="table-card">
          <table>
            <thead>
              <tr>
                <th>Номер</th>
                <th>Птичник</th>
                <th>Кросс</th>
                <th>Посадка</th>
                <th className="num">Голов</th>
                <th>Статус</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => (
                <tr
                  key={r.id}
                  className="clickable"
                  tabIndex={0}
                  onClick={() => openBatch(r.id)}
                  onKeyDown={(e) => handleRowKey(e, r.id)}
                >
                  <td className="strong">{r.number || "—"}</td>
                  <td>{r.house || "—"}</td>
                  <td>{r.crossBreed || "—"}</td>
                  <td>{fmtDate(r.plantedDate)}</td>
                  <td className="num">{fmtInt(r.headCount)}</td>
                  <td>
                    <span
                      className={`badge badge--${STATUS_CLASS[r.statusCode] ?? "closed"}`}
                    >
                      {statusLabel(r)}
                    </span>
                  </td>
                  <td className="arrow">
                    <ChevronRight size={16} />
                  </td>
                </tr>
              ))}
              {!loading && !error && rows.length === 0 && (
                <tr>
                  <td
                    colSpan={7}
                    style={{ textAlign: "center", color: "var(--muted)" }}
                  >
                    Партии не найдены
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </section>
      </main>
    </div>
  );
}

export default Batches;
