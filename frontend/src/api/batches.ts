/* eslint-disable @typescript-eslint/no-explicit-any */
import { http } from "./http";

/* ---------- Типы ---------- */

export interface Option {
  code: string;
  label: string;
  drugRequired?: boolean; // только для типов ветобработки
}

export interface Meta {
  crossBreeds: Option[];
  statuses: Option[];
  vetTreatmentTypes: Option[];
  qualityResults: Option[];
}

export interface House {
  id: number;
  name: string;
  capacity: number;
}

export interface BatchRow {
  id: number;
  number: string;
  house: string;
  crossBreed: string;
  plantedDate: string; // yyyy-MM-dd
  headCount: number | null;
  statusCode: string;
  statusLabel: string;
}

export interface BatchFilters {
  search?: string;
  houseId?: string;
  status?: string;
  plantedFrom?: string;
  plantedTo?: string;
}

/* ---------- Маппинг (формат ответов — «сверить») ---------- */

function toOptions(raw: any): Option[] {
  if (!Array.isArray(raw)) return [];
  return raw.map((item: any) => {
    if (typeof item === "string") return { code: item, label: item };
    const code = String(item.code ?? item.id ?? item.value ?? item.name);
    return {
      code,
      label: item.label ?? item.name ?? item.title ?? code,
      drugRequired: item.drugRequired,
    };
  });
}

export function toMeta(raw: any): Meta {
  return {
    crossBreeds: toOptions(raw?.crossBreeds),
    statuses: toOptions(raw?.statuses),
    vetTreatmentTypes: toOptions(raw?.vetTreatmentTypes),
    qualityResults: toOptions(raw?.qualityResults),
  };
}

export function toHouse(raw: any): House {
  return {
    id: raw.id,
    name: raw.name ?? raw.title ?? `Птичник ${raw.id}`,
    capacity: raw.capacity ?? 0,
  };
}

function textOf(v: any): string {
  if (v == null) return "";
  if (typeof v === "string") return v;
  return v.name ?? v.label ?? v.title ?? "";
}

export function toBatchRow(raw: any): BatchRow {
  const statusCode: string =
    typeof raw.status === "string"
      ? raw.status
      : (raw.status?.code ?? raw.statusCode ?? "");
  return {
    id: raw.id,
    number: raw.number ?? raw.batchNumber ?? "",
    house: raw.houseName ?? textOf(raw.house),
    crossBreed: textOf(raw.crossBreed ?? raw.cross),
    plantedDate:
      raw.plantedDate ??
      raw.plantingDate ??
      raw.plantDate ??
      raw.plantedAt ??
      "",
    headCount: raw.initialCount ?? raw.headCount ?? raw.currentCount ?? null,
    statusCode,
    statusLabel: raw.statusLabel ?? raw.status?.label ?? "",
  };
}

/* ---------- Запросы ---------- */

export async function fetchMeta(): Promise<Meta> {
  return toMeta(await http<any>("/api/batches/meta"));
}

export async function fetchHouses(): Promise<House[]> {
  const raw = await http<any>("/api/houses");
  const list = Array.isArray(raw) ? raw : (raw?.items ?? []);
  return list.map(toHouse);
}

export async function fetchBatches(f: BatchFilters): Promise<BatchRow[]> {
  const params = new URLSearchParams();
  (Object.keys(f) as (keyof BatchFilters)[]).forEach((key) => {
    const value = f[key]?.trim();
    if (value) params.set(key, value);
  });
  const qs = params.toString();
  const raw = await http<any>("/api/batches" + (qs ? `?${qs}` : ""));
  const list = Array.isArray(raw) ? raw : (raw?.items ?? raw?.content ?? []);
  return list.map(toBatchRow);
}

/* ---------- Отображение ---------- */

/** Код статуса → суффикс класса .badge--… из Batches.css */
export const STATUS_CLASS: Record<string, string> = {
  PLANTING: "plant",
  GROWING: "grow",
  WEIGHING: "weigh",
  SLAUGHTER: "slaughter",
  CLOSED: "closed",
};

/** 2025-05-12 → 12.05.2025 */
export function fmtDate(iso: string): string {
  if (!iso) return "—";
  const [y, m, d] = iso.slice(0, 10).split("-");
  return `${d}.${m}.${y}`;
}

export function fmtInt(n: number | null): string {
  return n == null ? "—" : n.toLocaleString("ru-RU");
}
