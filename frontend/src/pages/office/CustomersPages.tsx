import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { agentApi, customerApi } from '../../api/business';
import { useAuth } from '../../auth/AuthContext';
import { Icon } from '../../components/Icon';
import {
  Alert, Avatar, Card, EmptyState, ErrorAlert, Fact, Field, Modal, PageHeader, Pagination, Spinner, StatusBadge, toast,
} from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';
import { useNames } from '../../hooks/useNames';
import { date, humanize, inrShort, place } from '../../lib/format';

const CHANNEL_LABEL: Record<string, string> = { WEB: 'Website', APP: 'Mobile app', ADMIN_PANEL: 'Office' };

/** Onboarding form for a walk-in customer; they claim the account by OTP later. */
function OnboardCustomerForm({ onDone, onCancel }: { onDone: (userId: number) => void; onCancel?: () => void }) {
  const [form, setForm] = useState({ firstName: '', lastName: '', phone: '', email: '' });
  const action = useAction();
  async function submit(e: FormEvent) {
    e.preventDefault();
    const created = await action.run(() => agentApi.onboardCustomer({ firstName: form.firstName.trim(),
      lastName: form.lastName.trim() || undefined, phone: form.phone.trim(), email: form.email.trim() || undefined }));
    if (created) {
      toast(`${created.firstName} is on file. They can sign in with an OTP to ${created.phone}.`);
      onDone(created.userId);
    }
  }
  return (
    <form onSubmit={submit}>
      <div className="grid-2">
        <Field label="First name" required value={form.firstName} onChange={(e) => setForm({ ...form, firstName: e.target.value })} />
        <Field label="Last name" value={form.lastName} onChange={(e) => setForm({ ...form, lastName: e.target.value })} />
        <Field label="Mobile" required inputMode="tel" placeholder="98765 43210" value={form.phone}
          onChange={(e) => setForm({ ...form, phone: e.target.value })} hint="Used for OTP sign-in and SMS updates." />
        <Field label="Email" type="email" value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })}
          hint="Optional." />
      </div>
      <Alert kind="info">No password is set. The customer accepts the Terms and Privacy policy the first time they sign in.</Alert>
      <ErrorAlert error={action.error} />
      <div className="actions">
        <button type="submit" className="primary" disabled={action.busy}>Onboard customer</button>
        {onCancel && <button type="button" className="ghost" onClick={onCancel}>Cancel</button>}
      </div>
    </form>
  );
}

export function CustomersPage() {
  const { hasPermission } = useAuth();
  const navigate = useNavigate();
  const canView = hasPermission('CUSTOMER_VIEW');
  const canCreate = hasPermission('CUSTOMER_CREATE');
  const [search, setSearch] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(0);
  const [onboarding, setOnboarding] = useState(false);

  useEffect(() => {
    const t = setTimeout(() => { setQuery(search.trim()); setPage(0); }, 300);
    return () => clearTimeout(t);
  }, [search]);

  const { data, error, loading } = useApiData(
    () => (canView ? customerApi.search(query || undefined, page) : Promise.resolve(null)), [query, page, canView]);
  const name = useNames(data?.content.map((c) => c.onboardedByUserId) ?? []);

  if (!canView) {
    return (
      <section>
        <PageHeader title="Customers" subtitle="Put a walk-in or phone customer on file so you can register their plot or book for them." />
        <Card title="Onboard a customer"><OnboardCustomerForm onDone={(id) => navigate(`/admin/plots/new?customer=${id}`)} /></Card>
      </section>
    );
  }

  return (
    <section>
      <PageHeader title="Customers" subtitle="Everyone who buys or sells through MiniGaj — search by name, mobile or email."
        actions={canCreate && <button className="primary" onClick={() => setOnboarding(true)}><Icon name="plus" /> Onboard customer</button>} />
      <div className="filters">
        <label className="field" style={{ flex: '1 1 320px' }}>
          <span>Search</span>
          <input type="search" placeholder="Name, mobile number or email" value={search} onChange={(e) => setSearch(e.target.value)} />
        </label>
      </div>
      <ErrorAlert error={error} />
      {loading && !data && <Spinner />}
      {data && data.content.length === 0 && (
        <EmptyState icon="users" title={query ? `No customer matches “${query}”` : 'No customers yet'}
          action={canCreate && <button className="primary" onClick={() => setOnboarding(true)}>Onboard the first one</button>}>
          {query ? 'Check the spelling, or onboard them now.' : 'Customers you onboard or who sign up online appear here.'}
        </EmptyState>
      )}
      {data && data.content.length > 0 && (
        <>
          <div className="table-wrap">
            <table>
              <thead><tr><th>Customer</th><th>Mobile</th><th>Email</th><th>Joined via</th><th>Onboarded by</th><th>Joined</th></tr></thead>
              <tbody>
                {data.content.map((c) => {
                  const full = `${c.firstName} ${c.lastName ?? ''}`.trim();
                  return (
                    <tr key={c.userId} className="clickable" onClick={() => navigate(`/admin/customers/${c.userId}`)}>
                      <td>
                        <span style={{ display: 'flex', gap: '0.6rem', alignItems: 'center' }}>
                          <Avatar name={full} />
                          <span><Link to={`/admin/customers/${c.userId}`} onClick={(e) => e.stopPropagation()} className="strong">{full}</Link>
                            <span className="sub">#{c.userId}</span></span>
                        </span>
                      </td>
                      <td className="nowrap">{c.phone ?? '—'} {c.phoneVerified && <span className="verified-tag" title="Verified by OTP"><Icon name="check" size={12} /></span>}</td>
                      <td>{c.email ?? '—'}</td>
                      <td>{c.signupChannel ? <span className="chip">{CHANNEL_LABEL[c.signupChannel] ?? humanize(c.signupChannel)}</span> : '—'}</td>
                      <td>{c.onboardedByUserId ? name(c.onboardedByUserId) : <span className="muted">Self sign-up</span>}</td>
                      <td className="nowrap">{date(c.createdAt)}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          <Pagination page={data} onPage={setPage} />
        </>
      )}
      {onboarding && (
        <Modal title="Onboard a customer" onClose={() => setOnboarding(false)}>
          <OnboardCustomerForm onCancel={() => setOnboarding(false)} onDone={(id) => navigate(`/admin/customers/${id}`)} />
        </Modal>
      )}
    </section>
  );
}

export function CustomerDetailPage() {
  const { id = '' } = useParams();
  const { hasPermission } = useAuth();
  const { data, error, loading } = useApiData(() => customerApi.get(Number(id)), [id]);
  if (loading) return <Spinner />;
  if (!data) return <><PageHeader title="Customer" back={{ to: '/admin/customers', label: 'Customers' }} /><ErrorAlert error={error} /></>;

  const p = data.profile;
  const full = `${p.firstName} ${p.lastName ?? ''}`.trim();
  const qs = `customer=${p.userId}&name=${encodeURIComponent(full)}`;
  const staleConsents = data.consents.filter((c) => (c.type === 'TERMS' || c.type === 'PRIVACY') && !c.upToDate);

  return (
    <section>
      <PageHeader back={{ to: '/admin/customers', label: 'Customers' }}
        title={<span style={{ display: 'inline-flex', gap: '0.75rem', alignItems: 'center' }}><Avatar name={full} large />{full}</span>}
        subtitle={`Customer #${p.userId} · joined via ${CHANNEL_LABEL[p.signupChannel ?? ''] ?? humanize(p.signupChannel)}`} />

      {staleConsents.length > 0 && (
        <Alert kind="warning">
          {staleConsents.map((c) => humanize(c.type)).join(' and ')} not accepted yet — the customer must accept at first sign-in
          before they can book or pay online.
        </Alert>
      )}

      <div className="split">
        <div>
          <Card title="Contact">
            <div className="fact-grid">
              <Fact label="Mobile">{p.phone ?? '—'} {p.phoneVerified && <span className="verified-tag"><Icon name="check" size={12} /> OTP</span>}</Fact>
              <Fact label="Email">{p.email ?? '—'} {p.email && p.emailVerified && <span className="verified-tag"><Icon name="check" size={12} /></span>}</Fact>
              <Fact label="WhatsApp">{p.whatsappNo ?? '—'}</Fact>
              <Fact label="Language">{p.preferredLanguage?.toUpperCase() ?? '—'}</Fact>
            </div>
          </Card>
          <Card title="Profile & interests">
            <div className="fact-grid">
              <Fact label="Looking to">{humanize(p.intent)}</Fact>
              <Fact label="Budget">{p.budgetMin || p.budgetMax ? `${inrShort(p.budgetMin)} – ${inrShort(p.budgetMax)}` : '—'}</Fact>
              <Fact label="Occupation">{p.occupation ?? '—'}</Fact>
              <Fact label="Date of birth">{date(p.dateOfBirth)}</Fact>
            </div>
            {((p.investmentCategories?.length ?? 0) > 0 || (p.preferredMarkets?.length ?? 0) > 0) && (
              <div className="chips" style={{ marginTop: '0.8rem' }}>
                {p.investmentCategories?.map((c) => <span key={c} className="chip">{humanize(c)}</span>)}
                {p.preferredMarkets?.map((m) => <span key={m} className="chip"><Icon name="pin" size={12} />{m}</span>)}
              </div>
            )}
          </Card>
          <Card title="Addresses">
            {data.addresses.length === 0 && <p className="muted">No address on file.</p>}
            {data.addresses.map((a) => (
              <div key={a.id} className="doc-tile">
                <span className="doc-icon"><Icon name="home" /></span>
                <div className="doc-body">
                  <strong>{humanize(a.type)} {a.primary && <span className="badge plain tone-green">Primary</span>}</strong>
                  <span className="muted small">{place(a.line1, a.line2, a.village, a.city, a.district, a.state, a.postalCode)}</span>
                </div>
              </div>
            ))}
          </Card>
          <Card title="Consents">
            <div className="chips">
              {data.consents.map((c) => (
                <span key={c.type} className={`badge ${c.granted && c.upToDate ? 'tone-green' : c.type === 'MARKETING' ? 'tone-grey' : 'tone-amber'}`}>
                  {humanize(c.type)}: {c.granted ? (c.upToDate ? 'accepted' : 'old version') : 'not given'}
                </span>
              ))}
            </div>
          </Card>
        </div>
        <aside className="sticky">
          <Card title="Serve this customer">
            <p className="muted small">Start office work on their behalf. Everything is recorded against your name.</p>
            <div className="stack">
              {hasPermission('PROPERTY_CREATE') && (
                <Link className="button primary wide" to={`/admin/plots/new?${qs}`}><Icon name="plot" /> Register a plot for {p.firstName}</Link>
              )}
              {hasPermission('BOOKING_CREATE') && (
                <Link className="button wide" to={`/admin/bookings/new?${qs}`}><Icon name="receipt" /> Book a unit</Link>
              )}
              {hasPermission('LEAD_CREATE') && (
                <Link className="button wide" to={`/admin/leads?${qs}`}><Icon name="phone" /> Log a lead</Link>
              )}
            </div>
          </Card>
          <Card title="Account">
            <dl className="facts">
              <dt>Customer id</dt><dd>#{p.userId}</dd>
              <dt>Channel</dt><dd><StatusBadge status={p.signupChannel ?? 'WEB'} label={CHANNEL_LABEL[p.signupChannel ?? ''] ?? p.signupChannel} /></dd>
            </dl>
          </Card>
        </aside>
      </div>
    </section>
  );
}
