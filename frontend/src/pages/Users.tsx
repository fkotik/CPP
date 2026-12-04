import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { UserPlus } from "lucide-react";
import Sidebar from "../components/Sidebar";
import { ApiError, http } from "../api/http";
import { useAuth } from "../auth/AuthContext";
import { ROLE_LABEL } from "../auth/permissions";
import "./Batches.css";
import "./Users.css";

/* ---------- терпимый разбор ответов бэка ---------- */
type Rec = Record<string, unknown>;
const rec = (v: unknown): Rec => (v && typeof v === "object" ? (v as Rec) : {});

const str = (...vals: unknown[]): string => {
  for (const v of vals) {
    if (typeof v === "string" && v !== "") return v;
  }
  return "";
};

const numOrNull = (...vals: unknown[]): number | null => {
  for (const v of vals) {
    if (typeof v === "number" && Number.isFinite(v)) return v;
    if (typeof v === "string" && v.trim() !== "" && Number.isFinite(Number(v)))
      return Number(v);
  }
  return null;
};

const listOf = (raw: unknown): unknown[] => {
  if (Array.isArray(raw)) return raw;
  const r = rec(raw);
  if (Array.isArray(r.items)) return r.items as unknown[];
  if (Array.isArray(r.content)) return r.content as unknown[];
  return [];
};

const labelOfRole = (code: string, fallback = ""): string =>
  (ROLE_LABEL as Record<string, string>)[code] ?? (fallback || code);

interface RoleOpt {
  id: number;
  code: string;
  label: string;
}

function toRole(raw: unknown): RoleOpt {
  const r = rec(raw);
  const code = str(r.code, r.name, r.role);
  return {
    id: numOrNull(r.id, r.roleId) ?? 0,
    code,
    label: labelOfRole(code, str(r.label, r.title, r.name)),
  };
}

interface UserRow {
  id: number;
  fullName: string;
  login: string;
  roleCode: string;
  roleId: number | null;
  active: boolean;
}

function toUser(raw: unknown): UserRow {
  const r = rec(raw);
  const roleObj = rec(r.role);
  const fullName =
    str(r.fullName, r.fio) ||
    [r.surname, r.name, r.patronymic]
      .filter((x) => typeof x === "string" && x !== "")
      .join(" ");

  let active = true;
  if (typeof r.active === "boolean") active = r.active;
  else if (typeof r.isActive === "boolean") active = r.isActive;
  else if (typeof r.enabled === "boolean") active = r.enabled;
  else if (typeof r.deactivated === "boolean") active = !r.deactivated;

  return {
    id: numOrNull(r.id) ?? 0,
    fullName,
    login: str(r.login),
    roleCode:
      typeof r.role === "string"
        ? r.role
        : str(roleObj.code, roleObj.name, r.roleCode),
    roleId: numOrNull(r.roleId, roleObj.id),
    active,
  };
}

/* ---------- прочее ---------- */
const LOGIN_RE = /^[a-z0-9._-]{3,50}$/;

/* ФИО одним полем → surname, name, patronymic (остаток) */
function splitFullName(full: string) {
  const parts = full.trim().split(/\s+/).filter(Boolean);
  return {
    surname: parts[0] ?? "",
    name: parts[1] ?? "",
    patronymic: parts.length > 2 ? parts.slice(2).join(" ") : undefined,
  };
}

function initials(name: string): string {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => w[0].toUpperCase())
    .join("");
}

/* Ключи fieldErrors от бэка → ключи полей формы */
const FIELD_ALIAS: Record<string, string> = {
  surname: "fullName",
  name: "fullName",
  patronymic: "fullName",
  login: "login",
  password: "password",
  roleId: "roleId",
};
const SHOWN = ["fullName", "login", "password", "roleId"];

function Users() {
  const { user: me } = useAuth();

  const [users, setUsers] = useState<UserRow[]>([]);
  const [roles, setRoles] = useState<RoleOpt[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [reloadKey, setReloadKey] = useState(0);

  const [fullName, setFullName] = useState("");
  const [login, setLogin] = useState("");
  const [password, setPassword] = useState("");
  const [roleId, setRoleId] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState("");
  const [creating, setCreating] = useState(false);

  const [notice, setNotice] = useState("");
  const [actionError, setActionError] = useState("");
  const [busyId, setBusyId] = useState<number | null>(null);

  /* Справочник ролей: один раз */
  useEffect(() => {
    let cancelled = false;
    http<unknown>("/api/users/roles")
      .then((raw) => {
        if (!cancelled) setRoles(listOf(raw).map(toRole));
      })
      .catch((err) => {
        if (!cancelled)
          setLoadError(
            err instanceof ApiError ? err.message : "Не удалось загрузить роли",
          );
      });
    return () => {
      cancelled = true;
    };
  }, []);

  /* Список пользователей */
  useEffect(() => {
    let cancelled = false;
    http<unknown>("/api/users")
      .then((raw) => {
        if (cancelled) return;
        setUsers(listOf(raw).map(toUser));
        setLoadError("");
        setLoading(false);
      })
      .catch((err) => {
        if (cancelled) return;
        setLoadError(
          err instanceof ApiError
            ? err.message
            : "Не удалось загрузить пользователей",
        );
        setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [reloadKey]);

  const reload = () => setReloadKey((k) => k + 1);

  const validate = () => {
    const e: Record<string, string> = {};
    const parts = fullName.trim().split(/\s+/).filter(Boolean);
    if (parts.length < 2)
      e.fullName = "Введите фамилию и имя (отчество по желанию)";
    if (!LOGIN_RE.test(login))
      e.login = "3–50 символов: a-z, 0-9, точка, дефис, подчёркивание";
    else if (users.some((u) => u.login === login))
      e.login = "Такой логин уже есть";
    if (password.length < 8 || password.length > 72)
      e.password = "Пароль: от 8 до 72 символов";
    if (!roleId) e.roleId = "Выберите роль";
    return e;
  };

  const onCreate = async (ev: FormEvent) => {
    ev.preventDefault();
    if (creating) return;

    const local = validate();
    setErrors(local);
    setNotice("");
    if (Object.keys(local).length > 0) {
      setFormError("Проверьте выделенные поля");
      return;
    }
    setFormError("");

    const body = {
      ...splitFullName(fullName),
      login,
      roleId: Number(roleId),
      password,
    };
    // пароль в консоль не выводим
    console.log("POST /api/users", { ...body, password: "***" });

    setCreating(true);
    try {
      await http("/api/users", { method: "POST", body });
      setNotice(`Учётная запись «${login}» создана`);
      setFullName("");
      setLogin("");
      setPassword("");
      setRoleId("");
      setErrors({});
      reload();
    } catch (err) {
      if (!(err instanceof ApiError)) {
        setFormError("Не удалось создать учётную запись");
      } else {
        if (err.status === 422) {
          console.log("fieldErrors от бэка:", err.fieldErrors);
          const mapped: Record<string, string> = {};
          for (const [k, msg] of Object.entries(err.fieldErrors)) {
            mapped[FIELD_ALIAS[k] ?? k] = msg;
          }
          setErrors(mapped);
        }
        // 409: дубль логина
        setFormError(`${err.message} (код ${err.status})`);
      }
    } finally {
      setCreating(false);
    }
  };

  /* Деактивация / активация */
  const toggle = async (u: UserRow) => {
    if (busyId !== null) return;
    setBusyId(u.id);
    setNotice("");
    setActionError("");
    try {
      await http(`/api/users/${u.id}/${u.active ? "deactivate" : "activate"}`, {
        method: "POST",
      });
      reload();
    } catch (err) {
      // 409: нельзя деактивировать себя
      setActionError(
        err instanceof ApiError ? err.message : "Не удалось изменить статус",
      );
    } finally {
      setBusyId(null);
    }
  };

  /* Смена роли */
  const changeRole = async (u: UserRow, newRoleId: number) => {
    if (busyId !== null) return;
    setBusyId(u.id);
    setNotice("");
    setActionError("");
    try {
      await http(`/api/users/${u.id}/role`, {
        method: "PATCH",
        body: { roleId: newRoleId },
      });
      reload();
    } catch (err) {
      // 409: нельзя менять роль себе
      setActionError(
        err instanceof ApiError ? err.message : "Не удалось изменить роль",
      );
      reload(); // вернуть в списке прежнее значение
    } finally {
      setBusyId(null);
    }
  };

  const otherErrors = Object.entries(errors).filter(
    ([k]) => !SHOWN.includes(k),
  );
  const invalid = (key: string) => (errors[key] ? "us-invalid" : undefined);

  return (
    <div className="us-shell">
      <Sidebar />
      <main className="us-main">
        <h1 className="us-title">Пользователи</h1>
        <p className="us-sub">
          Учётные записи нельзя удалять — только деактивировать, чтобы сохранить
          историю действий.
        </p>

        {notice && (
          <div className="us-notice" role="status">
            {notice}
          </div>
        )}

        {(loadError || actionError) && (
          <div className="form-alert" role="alert">
            {loadError || actionError}
          </div>
        )}

        <form className="us-create" onSubmit={onCreate} noValidate>
          <h2 className="us-create__title">Новая учётная запись</h2>

          {formError && (
            <div className="form-alert" role="alert">
              {formError}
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

          <div className="us-create__row">
            <div className="field">
              <label htmlFor="fullName">
                ФИО <span className="req">*</span>
              </label>
              <input
                id="fullName"
                className={invalid("fullName")}
                placeholder="Фамилия Имя Отчество"
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
              />
              {errors.fullName && (
                <div className="us-error">{errors.fullName}</div>
              )}
            </div>

            <div className="field">
              <label htmlFor="login">
                Логин <span className="req">*</span>
              </label>
              <input
                id="login"
                className={invalid("login")}
                autoComplete="off"
                value={login}
                onChange={(e) => setLogin(e.target.value)}
              />
              {errors.login && <div className="us-error">{errors.login}</div>}
            </div>

            <div className="field">
              <label htmlFor="password">
                Пароль <span className="req">*</span>
              </label>
              <input
                id="password"
                type="password"
                className={invalid("password")}
                autoComplete="new-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
              {errors.password && (
                <div className="us-error">{errors.password}</div>
              )}
            </div>

            <div className="field">
              <label htmlFor="roleId">
                Роль <span className="req">*</span>
              </label>
              <select
                id="roleId"
                className={invalid("roleId")}
                value={roleId}
                onChange={(e) => setRoleId(e.target.value)}
              >
                <option value="">Выберите…</option>
                {roles.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.label}
                  </option>
                ))}
              </select>
              {errors.roleId && <div className="us-error">{errors.roleId}</div>}
            </div>

            <button
              type="submit"
              className="btn-primary us-create__btn"
              disabled={creating}
            >
              <UserPlus size={16} />
              {creating ? "Создание…" : "Создать"}
            </button>
          </div>
        </form>

        {loading ? (
          <p className="us-sub">Загрузка…</p>
        ) : (
          <ul className="us-list">
            {users.map((u) => {
              const isMe =
                me !== null &&
                me !== undefined &&
                (u.login === me.login || u.id === me.id);
              const busy = busyId === u.id;
              const currentRoleId =
                u.roleId ?? roles.find((r) => r.code === u.roleCode)?.id ?? "";
              return (
                <li key={u.id} className="us-item">
                  <span className={"us-avatar" + (u.active ? "" : " is-off")}>
                    {initials(u.fullName || u.login)}
                  </span>

                  <div className="us-info">
                    <strong className={"us-name" + (u.active ? "" : " is-off")}>
                      {u.fullName || u.login}
                    </strong>
                    <span className="us-meta">{u.login}</span>
                  </div>

                  <select
                    className="us-role"
                    aria-label={`Роль пользователя ${u.login}`}
                    value={currentRoleId}
                    disabled={isMe || busy}
                    title={isMe ? "Нельзя менять роль себе" : undefined}
                    onChange={(e) => changeRole(u, Number(e.target.value))}
                  >
                    {currentRoleId === "" && (
                      <option value="">{labelOfRole(u.roleCode) || "—"}</option>
                    )}
                    {roles.map((r) => (
                      <option key={r.id} value={r.id}>
                        {r.label}
                      </option>
                    ))}
                  </select>

                  <span
                    className={
                      "badge " + (u.active ? "badge--grow" : "badge--closed")
                    }
                  >
                    {u.active ? "Активна" : "Деактивирована"}
                  </span>

                  {u.active ? (
                    <button
                      type="button"
                      className="us-btn us-btn--danger"
                      disabled={isMe || busy}
                      title={isMe ? "Нельзя деактивировать себя" : undefined}
                      onClick={() => toggle(u)}
                    >
                      Деактивировать
                    </button>
                  ) : (
                    <button
                      type="button"
                      className="us-btn"
                      disabled={busy}
                      onClick={() => toggle(u)}
                    >
                      Активировать
                    </button>
                  )}
                </li>
              );
            })}
          </ul>
        )}
      </main>
    </div>
  );
}

export default Users;
