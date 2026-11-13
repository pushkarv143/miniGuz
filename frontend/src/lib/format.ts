/* Indian-market formatting: rupees in lakh / crore, land in gaj (sq yd), sq ft, acres. */

const SQ_M_PER = { GAJ: 0.83612736, SQ_FT: 0.09290304, ACRE: 4046.8564224, BIGHA: 2529.285264, HECTARE: 10000, SQ_METER: 1 } as const;
export type AreaUnitKey = keyof typeof SQ_M_PER;

export const AREA_UNIT_LABEL: Record<AreaUnitKey, string> = {
  GAJ: 'Gaj (sq yd)', SQ_FT: 'Sq ft', SQ_METER: 'Sq m', ACRE: 'Acre', HECTARE: 'Hectare', BIGHA: 'Bigha',
};
const AREA_SHORT: Record<AreaUnitKey, string> = {
  GAJ: 'gaj', SQ_FT: 'sq ft', SQ_METER: 'sq m', ACRE: 'acre', HECTARE: 'ha', BIGHA: 'bigha',
};

/** ₹9,00,000 (full Indian grouping). */
export function inr(value?: number | null): string {
  return value == null ? '—' : `₹${Number(value).toLocaleString('en-IN', { maximumFractionDigits: 0 })}`;
}

/** ₹45 L, ₹1.25 Cr, ₹75K — how Indian property portals show prices. */
export function inrShort(value?: number | null): string {
  if (value == null) return '—';
  const v = Number(value);
  const trim = (n: number) => n.toFixed(2).replace(/\.?0+$/, '');
  if (v >= 1e7) return `₹${trim(v / 1e7)} Cr`;
  if (v >= 1e5) return `₹${trim(v / 1e5)} L`;
  if (v >= 1e3) return `₹${trim(v / 1e3)}K`;
  return `₹${Math.round(v)}`;
}

export function priceRange(from?: number | null, to?: number | null): string {
  if (from == null) return 'Price on request';
  return to == null || to === from ? inrShort(from) : `${inrShort(from)} – ${inrShort(to)}`;
}

export function convertArea(sqM: number, unit: AreaUnitKey): number {
  return sqM / SQ_M_PER[unit];
}

/** 167 sq m -> "200 gaj" (or the chosen unit). */
export function area(sqM?: number | null, unit: AreaUnitKey = 'GAJ'): string {
  if (sqM == null) return '—';
  const v = convertArea(Number(sqM), unit);
  const digits = v >= 100 ? 0 : v >= 10 ? 1 : 2;
  return `${v.toLocaleString('en-IN', { maximumFractionDigits: digits })} ${AREA_SHORT[unit]}`;
}

export function areaWithUnit(value?: number | null, unit?: string): string {
  if (value == null) return '—';
  const short = AREA_SHORT[unit as AreaUnitKey] ?? unit?.toLowerCase() ?? '';
  return `${Number(value).toLocaleString('en-IN', { maximumFractionDigits: 2 })} ${short}`;
}

/** ₹4,500 / gaj */
export function perGaj(price?: number | null, sqM?: number | null): string {
  if (price == null || !sqM) return '—';
  return `${inr(Math.round(Number(price) / convertArea(Number(sqM), 'GAJ')))}/gaj`;
}

export function date(value?: string | null): string {
  return value ? new Date(value).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '—';
}

export function dateTime(value?: string | null): string {
  return value ? new Date(value).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' }) : '—';
}

/** "5 min ago", "3 days ago", "in 12 min". */
export function relative(value?: string | null): string {
  if (!value) return '—';
  const diff = (new Date(value).getTime() - Date.now()) / 1000;
  const abs = Math.abs(diff);
  const fmt = (n: number, u: string) => `${Math.round(n)} ${u}${Math.round(n) === 1 ? '' : 's'}`;
  const text = abs < 60 ? 'moments' : abs < 3600 ? fmt(abs / 60, 'min') : abs < 86400 ? fmt(abs / 3600, 'hour')
    : abs < 86400 * 30 ? fmt(abs / 86400, 'day') : abs < 86400 * 365 ? fmt(abs / (86400 * 30), 'month') : fmt(abs / (86400 * 365), 'year');
  if (abs < 60) return diff < 0 ? 'just now' : 'in a moment';
  return diff < 0 ? `${text} ago` : `in ${text}`;
}

export function today(): string {
  return new Date().toISOString().slice(0, 10);
}

const ACRONYMS = new Set(['kyc', 'noc', 'pan', 'upi', 'neft', 'rtgs', 'id', 'pos', 'gst']);

/** ENUM_VALUE -> "Enum value" (KYC_SUBMITTED -> "KYC submitted") */
export function humanize(value?: string | null): string {
  if (!value) return '—';
  const s = value.replace(/_/g, ' ').toLowerCase().split(' ')
    .map((w) => (ACRONYMS.has(w) ? w.toUpperCase() : w)).join(' ');
  return s.charAt(0).toUpperCase() + s.slice(1);
}

export function initials(name?: string | null): string {
  if (!name) return '?';
  return name.split(/\s+/).filter(Boolean).slice(0, 2).map((p) => p[0]!.toUpperCase()).join('');
}

export function place(...parts: (string | null | undefined)[]): string {
  return parts.filter(Boolean).join(', ');
}
