import { useEffect, useState, type InputHTMLAttributes, type ReactNode, type SelectHTMLAttributes, type TextareaHTMLAttributes } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../api/client';
import type { Page } from '../api/types';
import { humanize, initials } from '../lib/format';
import { Icon, type IconName } from './Icon';

/* --- Feedback ------------------------------------------------------------ */

export function Spinner({ label = 'Loading…' }: { label?: string }) {
  return <div className="spinner" role="status" aria-live="polite">{label}</div>;
}

const ALERT_ICON: Record<string, IconName> = { info: 'info', success: 'checkCircle', error: 'alert', warning: 'alert' };

export function Alert({ kind = 'info', children }: { kind?: 'info' | 'success' | 'error' | 'warning'; children: ReactNode }) {
  return (
    <div className={`alert alert-${kind}`} role={kind === 'error' ? 'alert' : 'status'}>
      <Icon name={ALERT_ICON[kind]!} size={18} />
      <div>{children}</div>
    </div>
  );
}

/** Shows an API error, including field / policy details when the server sent them. */
export function ErrorAlert({ error }: { error: unknown }) {
  if (!error) return null;
  if (error instanceof ApiError) {
    const details = Array.isArray(error.details) ? error.details : [];
    const missing = (error.details as { missingDocuments?: string[] } | undefined)?.missingDocuments;
    return (
      <Alert kind="error">
        <strong>{error.message}</strong>
        {details.length > 0 && (
          <ul>
            {details.map((d, i) => (
              <li key={i}>{typeof d === 'string' ? d : `${(d as { field: string }).field}: ${(d as { message: string }).message}`}</li>
            ))}
          </ul>
        )}
        {missing && <p>Missing: {missing.map(humanize).join(', ')}</p>}
      </Alert>
    );
  }
  return <Alert kind="error">{error instanceof Error ? error.message : 'Something went wrong'}</Alert>;
}

export function EmptyState({ icon = 'sparkle', title, children, action }: {
  icon?: IconName; title: string; children?: ReactNode; action?: ReactNode;
}) {
  return (
    <div className="empty">
      <div className="empty-icon"><Icon name={icon} size={24} /></div>
      <h3>{title}</h3>
      {children && <p>{children}</p>}
      {action}
    </div>
  );
}

/* --- Toasts --------------------------------------------------------------- */

type ToastItem = { id: number; text: string };
let toastListener: ((t: ToastItem) => void) | null = null;
let toastSeq = 0;

/** Short confirmation at the bottom right ("Payment recorded"). */
export function toast(text: string) {
  toastListener?.({ id: ++toastSeq, text });
}

export function Toaster() {
  const [items, setItems] = useState<ToastItem[]>([]);
  useEffect(() => {
    toastListener = (t) => {
      setItems((list) => [...list, t]);
      setTimeout(() => setItems((list) => list.filter((x) => x.id !== t.id)), 3500);
    };
    return () => { toastListener = null; };
  }, []);
  return (
    <div className="toast-stack" aria-live="polite">
      {items.map((t) => <div key={t.id} className="toast">{t.text}</div>)}
    </div>
  );
}

/* --- Form fields ---------------------------------------------------------- */

export function Field({ label, hint, ...input }: InputHTMLAttributes<HTMLInputElement> & { label: string; hint?: string }) {
  return (
    <label className={`field ${input.required ? 'required' : ''}`}>
      <span>{label}</span>
      <input {...input} />
      {hint && <small>{hint}</small>}
    </label>
  );
}

export function SelectField({ label, hint, children, ...select }: SelectHTMLAttributes<HTMLSelectElement> & {
  label: string; hint?: string; children: ReactNode;
}) {
  return (
    <label className={`field ${select.required ? 'required' : ''}`}>
      <span>{label}</span>
      <select {...select}>{children}</select>
      {hint && <small>{hint}</small>}
    </label>
  );
}

export function TextArea({ label, hint, ...area }: TextareaHTMLAttributes<HTMLTextAreaElement> & { label: string; hint?: string }) {
  return (
    <label className={`field ${area.required ? 'required' : ''}`}>
      <span>{label}</span>
      <textarea {...area} />
      {hint && <small>{hint}</small>}
    </label>
  );
}

/** <option>s for an enum, labelled "Sale deed" instead of SALE_DEED. */
export function EnumOptions({ values, labels }: { values: readonly string[]; labels?: Record<string, string> }) {
  return <>{values.map((v) => <option key={v} value={v}>{labels?.[v] ?? humanize(v)}</option>)}</>;
}

/* --- Layout pieces -------------------------------------------------------- */

export function PageHeader({ title, subtitle, back, actions, badge }: {
  title: ReactNode; subtitle?: ReactNode; back?: { to: string; label: string }; actions?: ReactNode; badge?: ReactNode;
}) {
  return (
    <header className="page-header">
      <div>
        {back && <div className="breadcrumb"><Link to={back.to}><Icon name="chevronLeft" size={14} /> {back.label}</Link></div>}
        <h1>{title}{badge}</h1>
        {subtitle && <p>{subtitle}</p>}
      </div>
      {actions && <div className="actions tight">{actions}</div>}
    </header>
  );
}

export function Card({ title, actions, children, className = '', flush }: {
  title?: ReactNode; actions?: ReactNode; children: ReactNode; className?: string; flush?: boolean;
}) {
  return (
    <section className={`card ${flush ? 'flush' : ''} ${className}`}>
      {(title || actions) && (
        <div className="card-header">{typeof title === 'string' ? <h2>{title}</h2> : title}{actions && <div className="actions tight">{actions}</div>}</div>
      )}
      {children}
    </section>
  );
}

export function Stat({ label, value, hint, icon, to, attention }: {
  label: string; value: ReactNode; hint?: ReactNode; icon?: IconName; to?: string; attention?: boolean;
}) {
  const body = (
    <>
      {icon && <span className="stat-icon"><Icon name={icon} size={18} /></span>}
      <span className="value">{value}</span>
      <span className="label">{label}</span>
      {hint && <span className="hint">{hint}</span>}
    </>
  );
  const cls = `stat ${attention ? 'alert-tone' : ''}`;
  return to ? <Link className={cls} to={to}>{body}</Link> : <div className={cls}>{body}</div>;
}

export function Tabs<T extends string>({ tabs, value, onChange }: {
  tabs: { value: T; label: string; count?: number }[]; value: T; onChange: (value: T) => void;
}) {
  return (
    <div className="tabs" role="tablist">
      {tabs.map((t) => (
        <button key={t.value} type="button" role="tab" aria-selected={t.value === value}
          className={t.value === value ? 'active' : ''} onClick={() => onChange(t.value)}>
          {t.label}{t.count != null && <span className="count">{t.count}</span>}
        </button>
      ))}
    </div>
  );
}

export function Modal({ title, onClose, children, footer, wide }: {
  title: string; onClose: () => void; children: ReactNode; footer?: ReactNode; wide?: boolean;
}) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);
  return (
    <div className="overlay" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose(); }}>
      <div className={`modal ${wide ? 'wide' : ''}`} role="dialog" aria-modal="true" aria-label={title}>
        <div className="modal-header">
          <h2>{title}</h2>
          <button type="button" className="ghost icon-only" aria-label="Close" onClick={onClose}><Icon name="x" /></button>
        </div>
        <div className="modal-body">{children}</div>
        {footer && <div className="modal-footer">{footer}</div>}
      </div>
    </div>
  );
}

export function Steps({ steps, current }: { steps: string[]; current: number }) {
  return (
    <ol className="steps" aria-label="Progress">
      {steps.map((s, i) => (
        <li key={s} className={`step ${i < current ? 'done' : ''} ${i === current ? 'current' : ''}`}
          aria-current={i === current ? 'step' : undefined}>
          <span className="dot">{i < current ? <Icon name="check" size={14} strokeWidth={2.6} /> : i + 1}</span>{s}
        </li>
      ))}
    </ol>
  );
}

export function Avatar({ name, large }: { name?: string | null; large?: boolean }) {
  return <span className={`avatar ${large ? 'lg' : ''}`} aria-hidden>{initials(name)}</span>;
}

export function Fact({ label, children }: { label: string; children: ReactNode }) {
  return <div className="fact"><span>{label}</span><strong>{children}</strong></div>;
}

/* --- Data ----------------------------------------------------------------- */

export function Pagination<T>({ page, onPage }: { page: Page<T>; onPage: (page: number) => void }) {
  if (page.totalPages <= 1) return <p className="muted">{page.totalElements} result(s)</p>;
  return (
    <div className="pagination">
      <span>Page {page.page + 1} of {page.totalPages} · {page.totalElements} result(s)</span>
      <div>
        <button className="sm" disabled={page.page === 0} onClick={() => onPage(page.page - 1)}>Previous</button>
        <button className="sm" disabled={page.page + 1 >= page.totalPages} onClick={() => onPage(page.page + 1)}>Next</button>
      </div>
    </div>
  );
}

export function StatusBadge({ status, label }: { status: string; label?: string }) {
  return <span className={`badge badge-${status.toLowerCase()}`}>{label ?? status.replace(/_/g, ' ')}</span>;
}

export function formatDate(value: string | null | undefined): string {
  return value ? new Date(value).toLocaleString() : '—';
}
