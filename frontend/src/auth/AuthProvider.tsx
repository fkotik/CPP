/* eslint-disable @typescript-eslint/no-explicit-any */
import { useCallback, useEffect, useMemo, useState } from "react";
import type { ReactNode } from "react";
import { http, setUnauthorizedHandler } from "../api/http";
import { AuthContext } from "./AuthContext";
import type { AuthState, AuthUser } from "./AuthContext";
import { ROLE_LABEL } from "./permissions";
import type { RoleCode } from "./permissions";

/* Формат ответа /api/auth/me и /api/auth/login — «сверить».
   Маппер терпим к вариантам: role строкой или объектом {code},
   ФИО целиком или по частям. */
function toAuthUser(raw: any): AuthUser {
  const roleRaw = raw?.role ?? raw?.roleCode;
  const role = (
    typeof roleRaw === "string" ? roleRaw : roleRaw?.code
  ) as RoleCode;
  if (!(role in ROLE_LABEL)) {
    console.warn("Неизвестная роль в ответе бэкенда:", raw);
  }

  const parts = [raw?.surname, raw?.name, raw?.patronymic].filter(Boolean);
  const fullName: string =
    raw?.fullName ?? raw?.fio ?? (parts.length ? parts.join(" ") : raw?.login);

  return { id: raw?.id, login: raw?.login, fullName, role };
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [loading, setLoading] = useState(true);

  // На старте узнаём, есть ли живая сессия
  useEffect(() => {
    let cancelled = false;
    http<any>("/api/auth/me", { skip401: true })
      .then((raw) => {
        if (!cancelled) setUser(toAuthUser(raw));
      })
      .catch(() => {
        if (!cancelled) setUser(null);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  // 401 в любом запросе = сессия кончилась: сбрасываем пользователя,
  // защищённые маршруты сами перекинут на вход
  useEffect(() => {
    setUnauthorizedHandler(() => setUser(null));
    return () => setUnauthorizedHandler(null);
  }, []);

  const signIn = useCallback(async (login: string, password: string) => {
    const raw = await http<any>("/api/auth/login", {
      method: "POST",
      body: { login, password },
      skip401: true, // при неверном пароле показываем message, без редиректа
    });
    const u = toAuthUser(raw);
    setUser(u);
    return u;
  }, []);

  const signOut = useCallback(async () => {
    try {
      await http("/api/auth/logout", { method: "POST", skip401: true });
    } catch {
      // сессии уже нет — всё равно выходим
    }
    setUser(null);
  }, []);

  const value = useMemo<AuthState>(
    () => ({ user, loading, signIn, signOut }),
    [user, loading, signIn, signOut],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
