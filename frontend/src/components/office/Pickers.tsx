import { useEffect, useState, type FormEvent } from 'react';
import {
  agentApi, customerApi, directoryApi, listingApi, type CustomerSummary, type Listing, type StaffMember, type Unit,
} from '../../api/business';
import { useAuth } from '../../auth/AuthContext';
import { useAction } from '../../hooks/useApiData';
import { area, inr, inrShort, place } from '../../lib/format';
import { Icon } from '../Icon';
import { Avatar, ErrorAlert, Field, StatusBadge } from '../ui';

/** A chosen customer, whether found in the directory or just onboarded. */
export interface PickedCustomer { userId: number; name: string; phone?: string; email?: string }

function useDebounced<T>(value: T, ms = 300): T {
  const [v, setV] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms);
    return () => clearTimeout(t);
  }, [value, ms]);
  return v;
}

/**
 * Find a customer by name / phone / email, or onboard a walk-in on the spot
 * (they claim the account later with an OTP to their phone).
 */
export function CustomerPicker({ value, onChange, label = 'Customer' }: {
  value: PickedCustomer | null; onChange: (c: PickedCustomer | null) => void; label?: string;
}) {
  const { hasPermission } = useAuth();
  const [search, setSearch] = useState('');
  const query = useDebounced(search);
  const [results, setResults] = useState<CustomerSummary[] | null>(null);
  const [searchError, setSearchError] = useState<unknown>(null);
  const [adding, setAdding] = useState(false);
  const [form, setForm] = useState({ firstName: '', lastName: '', phone: '', email: '' });
  const action = useAction();
  const canSearch = hasPermission('CUSTOMER_VIEW');

  useEffect(() => {
    if (!canSearch || value) return;
    let cancelled = false;
    customerApi.search(query || undefined).then((p) => { if (!cancelled) { setResults(p.content); setSearchError(null); } })
      .catch((e) => { if (!cancelled) setSearchError(e); });
    return () => { cancelled = true; };
  }, [query, canSearch, value]);

  if (value) {
    return (
      <div className="field">
        <span>{label}</span>
        <div className="doc-tile">
          <Avatar name={value.name} />
          <div className="doc-body"><strong>{value.name}</strong><span className="muted small">{[value.phone, value.email].filter(Boolean).join(' · ')}</span></div>
          <button type="button" className="sm" onClick={() => onChange(null)}>Change</button>
        </div>
      </div>
    );
  }

  // Not a <form>: the picker usually sits inside the page's own form (book / register plot).
  async function onboard(e: FormEvent | React.MouseEvent) {
    e.preventDefault();
    e.stopPropagation();
    if (!form.firstName.trim() || !form.phone.trim()) {
      action.setError(new Error('First name and mobile are required'));
      return;
    }
    const created = await action.run(() => agentApi.onboardCustomer({ firstName: form.firstName.trim(),
      lastName: form.lastName.trim() || undefined, phone: form.phone.trim(), email: form.email.trim() || undefined }));
    if (created) {
      onChange({ userId: created.userId, name: `${created.firstName} ${created.lastName ?? ''}`.trim(), phone: created.phone,
        email: created.email });
      setAdding(false);
    }
  }

  return (
    <div className="field">
      <span>{label}</span>
      {canSearch && !adding && (
        <>
          <input type="search" placeholder="Search by name, mobile or email" value={search} aria-label={`Search ${label.toLowerCase()}`}
            onChange={(e) => setSearch(e.target.value)} />
          <ErrorAlert error={searchError} />
          <div className="stack" style={{ gap: '0.3rem', marginTop: '0.4rem', maxHeight: 260, overflowY: 'auto' }}>
            {results?.map((c) => {
              const name = `${c.firstName} ${c.lastName ?? ''}`.trim();
              return (
                <button key={c.userId} type="button" className="doc-tile" style={{ textAlign: 'left', margin: 0 }}
                  onClick={() => onChange({ userId: c.userId, name, phone: c.phone, email: c.email })}>
                  <Avatar name={name} />
                  <span className="doc-body"><strong>{name}</strong><span className="muted small">{[c.phone, c.email].filter(Boolean).join(' · ')}</span></span>
                  <Icon name="chevronRight" size={16} />
                </button>
              );
            })}
            {results?.length === 0 && <p className="muted small">No customer found{query ? ` for “${query}”` : ''}.</p>}
          </div>
        </>
      )}
      {!canSearch && !adding && <p className="muted small">You can onboard a new customer here.</p>}
      {hasPermission('CUSTOMER_CREATE') && !adding && (
        <button type="button" className="sm" style={{ alignSelf: 'flex-start', marginTop: '0.4rem' }} onClick={() => setAdding(true)}>
          <Icon name="plus" size={15} /> New walk-in customer
        </button>
      )}
      {adding && (
        <div className="card soft" style={{ marginTop: '0.4rem' }}
          onKeyDown={(e) => { if (e.key === 'Enter' && (e.target as HTMLElement).tagName === 'INPUT') void onboard(e as unknown as FormEvent); }}>
          <div className="grid-2">
            <Field label="First name" required value={form.firstName} onChange={(e) => setForm({ ...form, firstName: e.target.value })} />
            <Field label="Last name" value={form.lastName} onChange={(e) => setForm({ ...form, lastName: e.target.value })} />
            <Field label="Mobile" required inputMode="tel" placeholder="98765 43210" value={form.phone}
              onChange={(e) => setForm({ ...form, phone: e.target.value })} hint="They sign in with an OTP to this number." />
            <Field label="Email" type="email" value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
          </div>
          <ErrorAlert error={action.error} />
          <div className="actions">
            <button type="button" className="primary sm" disabled={action.busy} onClick={onboard}>Create customer</button>
            <button type="button" className="sm ghost" onClick={() => setAdding(false)}>Cancel</button>
          </div>
        </div>
      )}
    </div>
  );
}

/** Choose an employee (lead owner, inspector); `permission` limits the list to people who hold it. */
export function StaffPicker({ value, onChange, permission, label = 'Assign to' }: {
  value: number | ''; onChange: (id: number | '') => void; permission?: string; label?: string;
}) {
  const [staff, setStaff] = useState<StaffMember[] | null>(null);
  const [error, setError] = useState<unknown>(null);
  useEffect(() => {
    directoryApi.staff(undefined, permission).then(setStaff).catch(setError);
  }, [permission]);
  return (
    <label className="field">
      <span>{label}</span>
      <select value={value} onChange={(e) => onChange(e.target.value ? Number(e.target.value) : '')} disabled={!staff}>
        <option value="">{staff ? 'Choose…' : 'Loading…'}</option>
        {staff?.map((s) => <option key={s.id} value={s.id}>{s.name}{s.roles.length ? ` — ${s.roles.join(', ').toLowerCase().replace(/_/g, ' ')}` : ''}</option>)}
      </select>
      {error != null && <small>Could not load staff.</small>}
    </label>
  );
}

/** Search published listings and pick one available unit. */
export function ListingUnitPicker({ listing, unit, onChange }: {
  listing: Listing | null; unit: Unit | null; onChange: (listing: Listing | null, unit: Unit | null) => void;
}) {
  const [search, setSearch] = useState('');
  const query = useDebounced(search);
  const [results, setResults] = useState<Listing[] | null>(null);
  useEffect(() => {
    if (listing) return;
    let cancelled = false;
    listingApi.search({ q: query || undefined, size: 12 }).then((p) => { if (!cancelled) setResults(p.content); })
      .catch(() => { if (!cancelled) setResults([]); });
    return () => { cancelled = true; };
  }, [query, listing]);

  if (listing) {
    return (
      <div className="field">
        <span>Plot & unit</span>
        <div className="doc-tile">
          <span className="doc-icon"><Icon name="plot" /></span>
          <div className="doc-body"><strong>{listing.title}</strong><span className="muted small">{listing.listingCode} · {place(listing.village, listing.district)}</span></div>
          <button type="button" className="sm" onClick={() => onChange(null, null)}>Change</button>
        </div>
        <div className="unit-list" style={{ marginTop: '0.5rem' }}>
          {listing.units.map((u) => (
            <label key={u.id} className={`unit ${u.status !== 'AVAILABLE' ? 'taken' : ''}`} style={{ cursor: u.status === 'AVAILABLE' ? 'pointer' : 'default' }}>
              <span className="checkbox" style={{ margin: 0 }}>
                <input type="radio" name="unit" disabled={u.status !== 'AVAILABLE'} checked={unit?.id === u.id}
                  onChange={() => onChange(listing, u)} />
                <span><strong>{u.label}</strong><span className="muted small">{area(u.areaSqM)} · {inr(u.price)}</span></span>
              </span>
              <StatusBadge status={u.status} />
            </label>
          ))}
        </div>
      </div>
    );
  }
  return (
    <div className="field">
      <span>Plot & unit</span>
      <input type="search" placeholder="Search listings by village, district or title" value={search}
        aria-label="Search listings" onChange={(e) => setSearch(e.target.value)} />
      <div className="stack" style={{ gap: '0.3rem', marginTop: '0.4rem', maxHeight: 300, overflowY: 'auto' }}>
        {results?.map((l) => (
          <button key={l.id} type="button" className="doc-tile" style={{ textAlign: 'left', margin: 0 }}
            disabled={l.unitsAvailable === 0} onClick={() => onChange(l, null)}>
            <span className="doc-icon"><Icon name="plot" /></span>
            <span className="doc-body"><strong>{l.title}</strong>
              <span className="muted small">{l.listingCode} · {place(l.village, l.district)} · {inrShort(l.priceFrom)} · {l.unitsAvailable}/{l.unitsTotal} available</span></span>
            <Icon name="chevronRight" size={16} />
          </button>
        ))}
        {results?.length === 0 && <p className="muted small">No published listing matches.</p>}
      </div>
    </div>
  );
}
