import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { ApiError } from "../api/http";
import { useAuth } from "../auth/AuthContext";
import { homePath } from "../auth/permissions";
import "./Login.css";

interface DemoRole {
  role: string;
  name: string;
  login: string;
  password: string;
}

const roles: DemoRole[] = [
  {
    role: "Технолог",
    name: "Игорь Соколов",
    login: "tech",
    password: "Demo123!",
  },
  {
    role: "Ветеринарный специалист",
    name: "Марина Орлова",
    login: "vet",
    password: "Demo123!",
  },
  {
    role: "Служба качества (ОТК)",
    name: "Елена Громова",
    login: "otk",
    password: "Demo123!",
  },
  {
    role: "Руководитель",
    name: "Павел Нестеров",
    login: "boss",
    password: "Demo123!",
  },
  {
    role: "Администратор системы",
    name: "Артём Лебедев",
    login: "admin",
    password: "Demo123!",
  },
];

// Чуть больше, чем время сжатия в CSS (0.8s)
const LEAVE_MS = 850;

function Login() {
  const navigate = useNavigate();
  const location = useLocation();
  const { user, loading, signIn, signOut } = useAuth();

  // true, если пришли с кнопки «Выйти»
  const fromApp = Boolean(
    (location.state as { fromApp?: boolean } | null)?.fromApp,
  );

  const [login, setLogin] = useState<string>("");
  const [password, setPassword] = useState<string>("");
  const [error, setError] = useState<string>("");
  const [busy, setBusy] = useState<boolean>(false);
  // Если пришли с «Выйти», стартуем в сжатом виде
  const [leaving, setLeaving] = useState<boolean>(fromApp);
  const timer = useRef<number | null>(null);
  // true с момента нажатия «Войти»: не даём эффекту ниже
  // перебить анимацию мгновенным переходом
  const signingIn = useRef<boolean>(false);

  // Пришли по «Выйти»: завершаем сессию на сервере и раскрываем страницу
  useEffect(() => {
    if (!fromApp) return;

    void signOut();

    const id = window.setTimeout(() => {
      setLeaving(false); // запускает обратную анимацию
      // Убираем флаг из истории, чтобы после F5 анимация не повторялась
      navigate(location.pathname, { replace: true, state: null });
    }, 50);

    return () => window.clearTimeout(id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // Сессия уже жива (F5 на «/» или кнопка «назад»): сразу в приложение.
  // Зависимость только loading: после signIn страница не должна уйти раньше анимации.
  useEffect(() => {
    if (!loading && user && !fromApp && !signingIn.current) {
      navigate(homePath(user.role), { replace: true });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [loading]);

  // Если ушли со страницы раньше времени, отменяем таймер
  useEffect(() => {
    return () => {
      if (timer.current) window.clearTimeout(timer.current);
    };
  }, []);

  const doLogin = async (loginValue: string, passwordValue: string) => {
    if (leaving || busy) return; // защита от повторного клика
    setError("");
    setBusy(true);
    signingIn.current = true;

    try {
      const u = await signIn(loginValue.trim(), passwordValue);
      const target = homePath(u.role); // админ на /users, остальные на /batches

      setLeaving(true); // запускает анимацию
      timer.current = window.setTimeout(() => navigate(target), LEAVE_MS);
    } catch (err) {
      signingIn.current = false;
      setBusy(false);
      setError(
        err instanceof ApiError ? err.message : "Не удалось выполнить вход",
      );
    }
  };

  const handleSubmit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    void doLogin(login, password);
  };

  // Демо-кнопка: подставляет данные и сразу входит
  const demoLogin = (role: DemoRole) => {
    setLogin(role.login);
    setPassword(role.password);
    void doLogin(role.login, role.password);
  };

  return (
    <div className={`login ${leaving ? "login--leaving" : ""}`}>
      {/* Левая сторона */}
      <section className="login__hero">
        <div className="login__logo">
          <svg
            xmlns="http://www.w3.org/2000/svg"
            width="24"
            height="24"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
            className="lucide lucide-bird preview-icon"
          >
            <path d="M16 7h.01" />
            <path d="M3.4 18H12a8 8 0 0 0 8-8V7a4 4 0 0 0-7.28-2.3L2 20" />
            <path d="m20 7 2 .5-2 .5" />
            <path d="M10 18v3" />
            <path d="M14 17.75V21" />
            <path d="M7 18a6 6 0 0 0 3.84-10.61" />
          </svg>

          <span className="login__logo-text">
            <span className="t-login">ЦПП</span>
            <span className="t-app">Паспорт партии</span>
          </span>
        </div>

        <h1 className="login__title">
          Цифровой паспорт <br /> партии
        </h1>

        <p className="login__footer">
          Цифровая платформа управления производством
        </p>
      </section>

      {/* Правая сторона */}
      <section className="login__form-wrap">
        <div className="login__form-box">
          <h2>Вход в систему</h2>
          <p className="login__subtitle">
            Введите логин и пароль, выданные администратором.
          </p>

          <form onSubmit={handleSubmit}>
            <label htmlFor="login">Логин</label>
            <input
              id="login"
              type="text"
              autoComplete="username"
              value={login}
              onChange={(e) => setLogin(e.target.value)}
            />

            <label htmlFor="password">Пароль</label>
            <input
              id="password"
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />

            {error && (
              <div className="login__error" role="alert">
                {error}
              </div>
            )}

            <button type="submit" className="login__submit" disabled={busy}>
              Войти
            </button>
          </form>

          {/* Демо-вход только в режиме разработки (npm run dev) */}
          {import.meta.env.DEV && (
            <div className="login__demo">
              <p className="login__demo-title">Демо-вход по ролям</p>
              <ul>
                {roles.map((r) => (
                  <li key={r.login}>
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => demoLogin(r)}
                    >
                      <span>{r.role}</span>
                      <span className="login__demo-name">{r.name}</span>
                    </button>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>
      </section>
    </div>
  );
}

export default Login;
