import { useEffect, useState } from 'react';
import { fetchBlobUrl } from '../api/client';

/** blob: URL of a protected file, revoked when the component goes away. Null while loading or on error. */
export function useBlobUrl(path: string | null | undefined): string | null {
  const [url, setUrl] = useState<string | null>(null);
  useEffect(() => {
    if (!path) return undefined;
    let current: string | null = null;
    let cancelled = false;
    fetchBlobUrl(path).then((u) => {
      if (cancelled) URL.revokeObjectURL(u);
      else { current = u; setUrl(u); }
    }).catch(() => setUrl(null));
    return () => {
      cancelled = true;
      if (current) URL.revokeObjectURL(current);
    };
  }, [path]);
  return url;
}
