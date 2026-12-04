import { createContext, useContext } from "react";
import type { RoleCode } from "./permissions";

export interface AuthUser {
  id: number;
  login: string;
  fullName: string;
  role: RoleCode;
}

export interface AuthState {
  user: AuthUser | null;
  /** true, пока на старте идёт GET /api/auth/me */
  loading: boolean;
  signIn: (login: string, password: string) => Promise<AuthUser>;
  signOut: () => Promise<void>;
}

export const AuthContext = createContext<AuthState | null>(null);

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth нужно вызывать внутри <AuthProvider>");
  return ctx;
}
