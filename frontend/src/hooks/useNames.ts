import { useEffect, useState } from 'react';
import { directoryApi } from '../api/business';

/**
 * Turns the user ids the business APIs return into names, batched and cached for the
 * page's lifetime. Ids the caller may not see stay unresolved (shown as "#12").
 */
const cache = new Map<number, string>();
const pending = new Set<number>();
let timer: ReturnType<typeof setTimeout> | null = null;
const listeners = new Set<() => void>();

function flush() {
  timer = null;
  const ids = [...pending];
  pending.clear();
  for (let i = 0; i < ids.length; i += 100) {
    const batch = ids.slice(i, i + 100);
    directoryApi.names(batch)
      .then((people) => {
        people.forEach((p) => cache.set(p.id, p.name));
        batch.filter((id) => !cache.has(id)).forEach((id) => cache.set(id, `#${id}`));
      })
      .catch(() => batch.forEach((id) => cache.set(id, `#${id}`)))
      .finally(() => listeners.forEach((l) => l()));
  }
}

export function useNames(ids: (number | null | undefined)[]): (id?: number | null) => string {
  const [, setTick] = useState(0);
  const key = ids.filter((id): id is number => id != null).sort().join(',');
  useEffect(() => {
    const listener = () => setTick((t) => t + 1);
    listeners.add(listener);
    const missing = key ? key.split(',').map(Number).filter((id) => !cache.has(id)) : [];
    if (missing.length) {
      missing.forEach((id) => pending.add(id));
      if (!timer) timer = setTimeout(flush, 30);
    }
    return () => { listeners.delete(listener); };
  }, [key]);
  return (id) => (id == null ? '—' : cache.get(id) ?? `#${id}`);
}

/** Test helper. */
export function clearNameCache() {
  cache.clear();
}
