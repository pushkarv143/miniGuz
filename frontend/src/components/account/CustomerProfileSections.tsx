import { useState, type FormEvent } from 'react';
import { authApi, meApi } from '../../api/endpoints';
import type {
  Address, AddressInput, AddressType, CustomerIntent, CustomerProfile, Gender, MaritalStatus, OtpChallenge, PlotType,
} from '../../api/types';
import { useAuth } from '../../auth/AuthContext';
import { useAction, useApiData } from '../../hooks/useApiData';
import { LanguageOptions } from '../LanguageOptions';
import { LocationFields } from '../LocationFields';
import { Alert, ErrorAlert, Field, SelectField, Spinner } from '../ui';

const PLOT_TYPES: PlotType[] = ['RESIDENTIAL', 'COMMERCIAL', 'AGRICULTURAL', 'INDUSTRIAL'];
const label = (value: string) => value.charAt(0) + value.slice(1).toLowerCase();

function Select<T extends string>({ title, value, options, onChange, disabled }: {
  title: string; value: T | ''; options: T[]; onChange: (v: T | '') => void; disabled?: boolean;
}) {
  return (
    <label className="field">
      <span>{title}</span>
      <select value={value} disabled={disabled} onChange={(e) => onChange(e.target.value as T | '')}>
        <option value="">—</option>
        {options.map((o) => <option key={o} value={o}>{label(o)}</option>)}
      </select>
    </label>
  );
}

/** Proves a (new) mobile number with an OTP; afterwards it is a sign-in number. */
export function PhoneVerification() {
  const { user, reloadUser, hasPermission } = useAuth();
  const [phone, setPhone] = useState('');
  const [code, setCode] = useState('');
  const [challenge, setChallenge] = useState<OtpChallenge | null>(null);
  const { busy, error, message, run } = useAction();
  if (!user || !hasPermission('PROFILE_UPDATE_OWN')) return null;

  async function send(event: FormEvent) {
    event.preventDefault();
    const sent = await run(() => authApi.phoneSend(phone));
    if (sent) setChallenge(sent);
  }

  async function verify(event: FormEvent) {
    event.preventDefault();
    if (!challenge) return;
    const done = await run(async () => {
      await authApi.phoneVerify(challenge.challengeId, code);
      await reloadUser();
      return true;
    }, 'Mobile number verified. You can now sign in with it.');
    if (done) {
      setChallenge(null);
      setCode('');
    }
  }

  return (
    <section className="card">
      <h2>{user.phoneVerified ? 'Change sign-in mobile' : 'Verify your mobile'}</h2>
      {!challenge ? (
        <form onSubmit={send}>
          <Field label="Mobile number" type="tel" required placeholder="98765 43210" value={phone}
            onChange={(e) => setPhone(e.target.value)} />
          <button type="submit" disabled={busy}>Send code</button>
        </form>
      ) : (
        <form onSubmit={verify}>
          <Alert kind="info">Code sent to {challenge.maskedPhone}.</Alert>
          <Field label="Code" inputMode="numeric" autoComplete="one-time-code" required value={code}
            onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))} />
          <button type="submit" className="primary" disabled={busy}>Verify</button>
        </form>
      )}
      {message && <Alert kind="success">{message}</Alert>}
      <ErrorAlert error={error} />
    </section>
  );
}

/** Personal details and preferences (the original UserDetails / UserProfile fields). */
export function PersonalDetailsForm() {
  const { hasPermission } = useAuth();
  const { data, error: loadError, loading, setData } = useApiData(meApi.profile, []);
  if (loading) return <Spinner />;
  if (!data) return <ErrorAlert error={loadError} />;
  return <PersonalDetailsEditor profile={data} canEdit={hasPermission('PROFILE_UPDATE_OWN')} onSaved={setData} />;
}

function PersonalDetailsEditor({ profile, canEdit, onSaved }: {
  profile: CustomerProfile; canEdit: boolean; onSaved: (p: CustomerProfile) => void;
}) {
  const [form, setForm] = useState({
    dateOfBirth: profile.dateOfBirth ?? '', gender: (profile.gender ?? '') as Gender | '',
    maritalStatus: (profile.maritalStatus ?? '') as MaritalStatus | '', occupation: profile.occupation ?? '',
    whatsappNo: profile.whatsappNo ?? '', alternateNo: profile.alternateNo ?? '',
    preferredLanguage: profile.preferredLanguage, intent: (profile.intent ?? '') as CustomerIntent | '',
    budgetMin: profile.budgetMin?.toString() ?? '', budgetMax: profile.budgetMax?.toString() ?? '',
    investmentCategories: profile.investmentCategories, preferredMarkets: profile.preferredMarkets.join(', '),
  });
  const { busy, error, message, run } = useAction();
  const set = (key: keyof typeof form) => (e: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [key]: e.target.value });

  function toggleCategory(type: PlotType) {
    const has = form.investmentCategories.includes(type);
    setForm({ ...form, investmentCategories: has ? form.investmentCategories.filter((t) => t !== type)
      : [...form.investmentCategories, type] });
  }

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    const saved = await run(() => meApi.updateProfile({
      dateOfBirth: form.dateOfBirth || null, gender: form.gender || null, maritalStatus: form.maritalStatus || null,
      occupation: form.occupation || null, whatsappNo: form.whatsappNo || null, alternateNo: form.alternateNo || null,
      preferredLanguage: form.preferredLanguage || null, intent: form.intent || null,
      budgetMin: form.budgetMin === '' ? null : Number(form.budgetMin),
      budgetMax: form.budgetMax === '' ? null : Number(form.budgetMax),
      investmentCategories: form.investmentCategories,
      preferredMarkets: form.preferredMarkets.split(',').map((m) => m.trim()).filter(Boolean),
    }), 'Details saved.');
    if (saved) onSaved(saved);
  }

  return (
    <section className="card">
      <h2>Personal details</h2>
      <form onSubmit={onSubmit}>
        <fieldset disabled={!canEdit} className="plain">
          <div className="row">
            <Field label="Date of birth" type="date" value={form.dateOfBirth} onChange={set('dateOfBirth')} />
            <Select title="Gender" value={form.gender} options={['MALE', 'FEMALE', 'OTHER']}
              onChange={(v) => setForm({ ...form, gender: v })} />
            <Select title="Marital status" value={form.maritalStatus} options={['SINGLE', 'MARRIED', 'DIVORCED', 'WIDOWED']}
              onChange={(v) => setForm({ ...form, maritalStatus: v })} />
          </div>
          <div className="row">
            <Field label="Occupation" value={form.occupation} onChange={set('occupation')} />
            <Field label="WhatsApp number" type="tel" value={form.whatsappNo} onChange={set('whatsappNo')} />
            <Field label="Alternate number" type="tel" value={form.alternateNo} onChange={set('alternateNo')} />
          </div>
          <h3>What are you looking for?</h3>
          <div className="row">
            <Select title="I want to" value={form.intent} options={['BUYER', 'SELLER', 'BOTH']}
              onChange={(v) => setForm({ ...form, intent: v })} />
            <Field label="Budget from (₹)" type="number" min={0} value={form.budgetMin} onChange={set('budgetMin')} />
            <Field label="Budget up to (₹)" type="number" min={0} value={form.budgetMax} onChange={set('budgetMax')} />
            <SelectField label="Language" value={form.preferredLanguage ?? ''}
              onChange={(e) => setForm({ ...form, preferredLanguage: e.target.value })}>
              <LanguageOptions current={form.preferredLanguage ?? undefined} empty="—" />
            </SelectField>
          </div>
          <div className="checkbox-grid">
            {PLOT_TYPES.map((type) => (
              <label key={type} className="checkbox">
                <input type="checkbox" checked={form.investmentCategories.includes(type)} onChange={() => toggleCategory(type)} />
                {label(type)} plots
              </label>
            ))}
          </div>
          <Field label="Preferred markets" value={form.preferredMarkets} onChange={set('preferredMarkets')}
            hint="Cities or countries, comma separated (e.g. Jaipur, Dubai)" />
        </fieldset>
        {message && <Alert kind="success">{message}</Alert>}
        <ErrorAlert error={error} />
        {canEdit && <button type="submit" className="primary" disabled={busy}>Save details</button>}
      </form>
    </section>
  );
}

const EMPTY_ADDRESS: AddressInput = { type: 'HOME', line1: '', state: '', city: '', district: '', postalCode: '' };

/** The customer's addresses; exactly one is primary. */
export function AddressesSection() {
  const { hasPermission } = useAuth();
  const canEdit = hasPermission('PROFILE_UPDATE_OWN');
  const { data, error: loadError, loading, reload } = useApiData(meApi.addresses, []);
  const [form, setForm] = useState<AddressInput | null>(null);
  const { busy, error, run } = useAction();

  async function save(event: FormEvent) {
    event.preventDefault();
    if (!form) return;
    const saved = await run(() => meApi.addAddress(form));
    if (saved) {
      setForm(null);
      await reload();
    }
  }

  async function act(action: () => Promise<unknown>) {
    if (await run(action) !== undefined) await reload();
  }

  const set = (key: keyof AddressInput) => (e: React.ChangeEvent<HTMLInputElement>) =>
    form && setForm({ ...form, [key]: e.target.value || undefined });

  return (
    <section className="card">
      <h2>Addresses</h2>
      {loading && <Spinner />}
      <ErrorAlert error={loadError ?? error} />
      {data?.length === 0 && <p className="muted">No address yet.</p>}
      <ul className="plain-list">
        {data?.map((a: Address) => (
          <li key={a.id}>
            <strong>{label(a.type)}</strong>{a.primary && ' · primary'} — {[a.line1, a.line2, a.village, a.city, a.district,
              a.state, a.postalCode].filter(Boolean).join(', ')}
            {canEdit && (
              <span className="actions">
                {!a.primary && (
                  <button type="button" className="link" disabled={busy}
                    onClick={() => void act(() => meApi.updateAddress(a.id, { ...a, primary: true }))}>Make primary</button>
                )}
                <button type="button" className="link" disabled={busy}
                  onClick={() => void act(() => meApi.deleteAddress(a.id))}>Delete</button>
              </span>
            )}
          </li>
        ))}
      </ul>
      {canEdit && !form && <button type="button" onClick={() => setForm({ ...EMPTY_ADDRESS })}>Add address</button>}
      {form && (
        <form onSubmit={save}>
          <div className="row">
            <Select title="Type" value={form.type} options={['HOME', 'OFFICE', 'KYC', 'OTHER'] as AddressType[]}
              onChange={(v) => setForm({ ...form, type: (v || 'HOME') as AddressType })} />
            <Field label="Address line 1" required value={form.line1} onChange={set('line1')} />
          </div>
          <div className="row">
            <Field label="Address line 2" value={form.line2 ?? ''} onChange={set('line2')} />
            <Field label="Landmark" value={form.landmark ?? ''} onChange={set('landmark')} />
          </div>
          <LocationFields value={form} onChange={(patch) => setForm({ ...form, ...patch })} />
          <button type="submit" className="primary" disabled={busy}>Save address</button>{' '}
          <button type="button" onClick={() => setForm(null)}>Cancel</button>
        </form>
      )}
    </section>
  );
}

/**
 * Shown across the customer area while the Terms of Use or Privacy Policy is not accepted
 * in its current version: customers onboarded at the office never saw them, and a changed
 * document needs a new acceptance. Booking and paying online are refused until then.
 */
export function RequiredConsentsBanner() {
  const { data, setData } = useApiData(meApi.consents, []);
  const { busy, error, run } = useAction();
  const missing = data?.filter((c) => c.type !== 'MARKETING' && !(c.granted && c.upToDate)) ?? [];

  async function acceptAll() {
    let updated: Awaited<ReturnType<typeof meApi.decideConsent>> | undefined;
    for (const c of missing) {
      updated = await run(() => meApi.decideConsent(c.type, true));
      if (!updated) return;
    }
    if (updated) setData(updated);
  }

  if (missing.length === 0) return null;
  const changed = missing.some((c) => c.acceptedVersion);
  const names = missing.map((c) => (c.type === 'TERMS' ? 'Terms of Use' : 'Privacy Policy')).join(' and ');
  return (
    <Alert kind="warning">
      {changed ? `Our ${names} changed.` : `Please accept our ${names}.`} You need to accept before you can reserve a
      plot or pay online.{' '}
      <button type="button" className="link" disabled={busy} onClick={() => void acceptAll()}>Accept</button>
      <ErrorAlert error={error} />
    </Alert>
  );
}

/** Marketing opt-in / opt-out (terms and privacy: see RequiredConsentsBanner). */
export function CommunicationPreferences() {
  const { hasPermission } = useAuth();
  const { data, setData } = useApiData(meApi.consents, []);
  const { busy, error, run } = useAction();
  const marketing = data?.find((c) => c.type === 'MARKETING');

  async function decide(type: 'MARKETING', granted: boolean) {
    const updated = await run(() => meApi.decideConsent(type, granted));
    if (updated) setData(updated);
  }

  if (!data) return null;
  return (
    <section className="card">
      <h2>Communication</h2>
      <label className="checkbox">
        <input type="checkbox" disabled={busy || !hasPermission('PROFILE_UPDATE_OWN')} checked={!!marketing?.granted}
          onChange={(e) => void decide('MARKETING', e.target.checked)} />
        Send me offers and new listings
      </label>
      <ErrorAlert error={error} />
    </section>
  );
}
