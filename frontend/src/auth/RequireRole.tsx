import { Navigate } from "react-router-dom";
import type { ReactNode } from "react";
import { useAuth } from "./AuthContext";
import { homePath } from "./permissions";
import type { RoleCode } from "./permissions";

interface Props {
  roles: RoleCode[];
  children: ReactNode;
}

function RequireRole({ roles, children }: Props) {
  const { user, loading } = useAuth();

  if (loading) return <div style={{ padding: 28 }}>Загрузка…</div>;
  if (!user) return <Navigate to="/" replace />;
  if (!roles.includes(user.role)) {
    return <Navigate to={homePath(user.role)} replace />;
  }
  return <>{children}</>;
}

export default RequireRole;
