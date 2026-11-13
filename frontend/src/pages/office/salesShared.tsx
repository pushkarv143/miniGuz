import { useEffect, useState } from 'react';
import type { CounterMethod, Payment } from '../../api/business';

/** Helpers shared by the office sales and money screens. */

export const METHOD_LABEL: Record<CounterMethod, string> = {
  CASH: 'Cash', UPI: 'UPI', NEFT_RTGS: 'NEFT / RTGS', CHEQUE: 'Cheque', DEMAND_DRAFT: 'Demand draft', CARD_POS: 'Card machine',
};

/** Where the money came in: at a branch counter or online through the gateway. */
export function channelOf(p: Pick<Payment, 'provider'>): 'Counter' | 'Online' {
  return p.provider === 'counter' ? 'Counter' : 'Online';
}

/** "UPI:UTR123" -> "UPI · UTR123" (counter payments carry method and receipt / UTR number). */
export function counterReference(reference?: string): string {
  if (!reference) return 'At the counter';
  const [method, ...rest] = reference.split(':');
  return `${METHOD_LABEL[method as CounterMethod] ?? method} · ${rest.join(':')}`;
}

/** Seconds left until `until` (negative once passed), ticking every second. */
export function useSecondsLeft(until?: string | null): number | null {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (!until) return undefined;
    const t = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(t);
  }, [until]);
  if (!until) return null;
  return Math.floor((new Date(until).getTime() - now) / 1000);
}

/** 754 -> "12:34" */
export function mmss(seconds: number): string {
  const s = Math.max(0, seconds);
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
}

export function HoldCountdown({ until }: { until?: string | null }) {
  const left = useSecondsLeft(until);
  if (left == null) return null;
  return <span className={`hold-chip ${left <= 0 ? 'over' : ''}`}>{left <= 0 ? 'Hold lapsed' : `${mmss(left)} left`}</span>;
}

export function greeting(): string {
  const h = new Date().getHours();
  return h < 12 ? 'Good morning' : h < 17 ? 'Good afternoon' : 'Good evening';
}
