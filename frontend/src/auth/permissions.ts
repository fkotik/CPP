import type { LucideIcon } from "lucide-react";
import {
  ClipboardList,
  FilePlus,
  Scale,
  Syringe,
  FileText,
  Users,
  Factory,
} from "lucide-react";

export type RoleCode = "TECHNOLOGIST" | "VET" | "QC" | "MANAGER" | "ADMIN";

export const ROLE_LABEL: Record<RoleCode, string> = {
  TECHNOLOGIST: "Технолог",
  VET: "Ветеринарный специалист",
  QC: "Служба качества (ОТК)",
  MANAGER: "Руководитель",
  ADMIN: "Администратор системы",
};

export interface NavItem {
  to: string;
  label: string;
  icon: LucideIcon;
}

const BATCHES: NavItem = {
  to: "/batches",
  label: "Партии",
  icon: ClipboardList,
};

// Меню собрано по макетам и таблице ролей из описания бэкенда
export function navFor(role: RoleCode): NavItem[] {
  switch (role) {
    case "TECHNOLOGIST":
      return [
        BATCHES,
        { to: "/newbatch", label: "Новая партия", icon: FilePlus },
        { to: "/weighing", label: "Взвешивание", icon: Scale },
      ];
    case "VET":
      return [BATCHES, { to: "/vet", label: "Ветзапись", icon: Syringe }];
    case "QC":
      return [
        BATCHES,
        { to: "/slaughter", label: "Убой и качество", icon: Factory },
      ];
    case "MANAGER":
      return [BATCHES, { to: "/reports", label: "Отчёт", icon: FileText }];
    case "ADMIN":
      return [{ to: "/users", label: "Пользователи", icon: Users }];
  }
}

// Куда вести после входа: админа на пользователей, остальных на партии
export const homePath = (role: RoleCode) =>
  role === "ADMIN" ? "/users" : "/batches";
