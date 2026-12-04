import { Link, NavLink } from "react-router-dom";
import { Bird, LogOut } from "lucide-react";
import { useAuth } from "../auth/AuthContext";
import { ROLE_LABEL, navFor } from "../auth/permissions";

function Sidebar() {
  const { user } = useAuth();
  if (!user) return null;

  return (
    <aside className="sidebar">
      <div>
        <div className="sidebar__logo">
          <Bird size={24} />
          <span>Паспорт партии</span>
        </div>

        <nav className="sidebar__nav">
          {navFor(user.role).map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              className={({ isActive }) =>
                "sidebar__item" + (isActive ? " is-active" : "")
              }
            >
              <item.icon size={16} />
              {item.label}
            </NavLink>
          ))}
        </nav>
      </div>

      <div className="sidebar__user">
        <strong>{user.fullName}</strong>
        <span>{ROLE_LABEL[user.role]}</span>
        <Link className="sidebar__logout" to="/" state={{ fromApp: true }}>
          <LogOut size={14} />
          Выйти
        </Link>
      </div>
    </aside>
  );
}

export default Sidebar;
