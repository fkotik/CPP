export class ApiError extends Error {
  status: number;
  fieldErrors: Record<string, string>;

  constructor(
    status: number,
    message: string,
    fieldErrors: Record<string, string> = {},
  ) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.fieldErrors = fieldErrors;
  }
}

let onUnauthorized: (() => void) | null = null;

export function setUnauthorizedHandler(fn: (() => void) | null) {
  onUnauthorized = fn;
}

const DEFAULT_MESSAGES: Record<number, string> = {
  400: "Некорректный запрос",
  401: "Требуется вход",
  403: "Нет доступа",
  404: "Не найдено",
  409: "Действие невозможно",
  422: "Проверьте заполнение полей",
};

interface Options {
  method?: string;
  body?: unknown;
  /** true — не считать 401 «сессией истекла» (логин, /me, logout) */
  skip401?: boolean;
}

export async function http<T>(url: string, options: Options = {}): Promise<T> {
  const { method = "GET", body, skip401 = false } = options;

  const headers: Record<string, string> = { Accept: "application/json" };
  if (body !== undefined) headers["Content-Type"] = "application/json";

  let res: Response;
  try {
    res = await fetch(url, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new ApiError(0, "Нет связи с сервером");
  }

  // 204 — тела нет (например, slaughter-result, когда результата ещё нет)
  if (res.status === 204) return null as T;

  if (!res.ok) {
    let message = DEFAULT_MESSAGES[res.status] ?? `Ошибка ${res.status}`;
    let fieldErrors: Record<string, string> = {};
    try {
      const data = await res.json();
      if (typeof data?.message === "string") message = data.message;
      // формат fieldErrors — «поле → сообщение» (сверить на реальном 422)
      if (data?.fieldErrors && typeof data.fieldErrors === "object") {
        fieldErrors = data.fieldErrors;
      }
    } catch {
      // тело не JSON — оставляем сообщение по умолчанию
    }
    if (res.status === 401 && !skip401) onUnauthorized?.();
    throw new ApiError(res.status, message, fieldErrors);
  }

  const text = await res.text();
  return (text ? JSON.parse(text) : null) as T;
}
