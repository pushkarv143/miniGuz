import { useEffect, useState, type ChangeEvent, type FormEvent } from 'react';
import { agentApi, type Agent, type AgentStatus, type AgentType } from '../../api/business';
import type { Gender, MaritalStatus } from '../../api/types';
import { useAuth } from '../../auth/AuthContext';
import { Can } from '../../auth/Can';
import { Icon } from '../../components/Icon';
import { LanguageOptions } from '../../components/LanguageOptions';
import { LocationFields } from '../../components/LocationFields';
import {
  Alert, Avatar, Card, EmptyState, ErrorAlert, Field, Modal, PageHeader, Pagination, SelectField, Spinner, StatusBadge, Tabs,
  TextArea, toast,
} from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';
import { date, humanize } from '../../lib/format';

type Tab = AgentStatus | '';
const TABS: { value: Tab; label: string }[] = [
  { value: '', label: 'All agents' },
  { value: 'PENDING_APPROVAL', label: 'Waiting for approval' },
  { value: 'ACTIVE', label: 'Active' },
  { value: 'SUSPENDED', label: 'Suspended' },
];

function MyAgentCode() {
  const me = useApiData(() => agentApi.me().catch(() => null), []);
  if (!me.data) return null;
  const a = me.data;
  return (
    <Card className="soft">
      <div style={{ display: 'flex', gap: '1rem', alignItems: 'center', flexWrap: 'wrap' }}>
        <span className="stat-icon"><Icon name="handshake" /></span>
        <div style={{ flex: 1 }}>
          <span className="muted small">Your agent code — give it to customers so bookings are credited to you</span>
          <div className="code" style={{ fontSize: '1.4rem', fontWeight: 800 }}>{a.agentCode}</div>
        </div>
        <div className="muted small">{a.downlineCount} agent(s) in your network · commission {a.commissionRate ?? 'plan default'}%</div>
        <button className="sm" onClick={() => { void navigator.clipboard?.writeText(a.agentCode); toast('Agent code copied'); }}>Copy</button>
      </div>
    </Card>
  );
}

export function AgentsPage() {
  const { user, hasPermission } = useAuth();
  const [status, setStatus] = useState<Tab>('');
  const [search, setSearch] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [rejecting, setRejecting] = useState<Agent | null>(null);
  const [editing, setEditing] = useState<Agent | null>(null);
  useEffect(() => {
    const t = setTimeout(() => { setQuery(search.trim()); setPage(0); }, 300);
    return () => clearTimeout(t);
  }, [search]);
  const { data, error, loading, reload } = useApiData(
    () => agentApi.list({ status, search: query || undefined, page }), [status, query, page]);
  const action = useAction();

  async function approve(a: Agent) {
    if (await action.run(() => agentApi.approve(a.userId))) { toast(`${a.firstName} approved — invitation sent`); void reload(); }
  }
  async function setActive(a: Agent, next: 'ACTIVE' | 'SUSPENDED') {
    if (await action.run(() => agentApi.update(a.userId, { status: next }))) {
      toast(next === 'SUSPENDED' ? `${a.firstName} suspended and signed out` : `${a.firstName} reactivated`);
      void reload();
    }
  }

  return (
    <section>
      <PageHeader title="Agents" subtitle="Your field network. Agents bring land and buyers; each sale earns them and their sponsor a commission."
        actions={<Can permission="AGENT_CREATE"><button className="primary" onClick={() => setCreating(true)}><Icon name="plus" /> Onboard agent</button></Can>} />
      <MyAgentCode />
      <Tabs tabs={TABS} value={status} onChange={(v) => { setStatus(v); setPage(0); }} />
      <div className="filters">
        <label className="field" style={{ flex: '1 1 320px' }}>
          <span>Search</span>
          <input type="search" placeholder="Name, email or agent code" value={search} onChange={(e) => setSearch(e.target.value)} />
        </label>
      </div>
      <ErrorAlert error={error ?? action.error} />
      {loading && !data && <Spinner />}
      {data && data.content.length === 0 && (
        <EmptyState icon="handshake" title={status === 'PENDING_APPROVAL' ? 'No agent is waiting for approval' : 'No agents here'}>
          {status === 'PENDING_APPROVAL' ? 'Sub-agents recruited by your agents appear here for approval.' : 'Onboard agents to grow your network.'}
        </EmptyState>
      )}
      {data && data.content.length > 0 && (
        <>
          <div className="table-wrap">
            <table>
              <thead><tr><th>Agent</th><th>Code</th><th>Sponsor</th><th>Level</th><th>Network</th><th>Commission</th><th>Status</th><th /></tr></thead>
              <tbody>
                {data.content.map((a) => {
                  const full = `${a.firstName} ${a.lastName ?? ''}`.trim();
                  const self = a.userId === user?.id;
                  return (
                    <tr key={a.userId}>
                      <td>
                        <span style={{ display: 'flex', gap: '0.6rem', alignItems: 'center', paddingLeft: `${Math.min(a.depth, 6) * 14}px` }}>
                          {a.depth > 0 && <span className="muted">↳</span>}
                          <Avatar name={full} />
                          <span><span className="strong">{full}</span>{self && <span className="badge plain tone-blue" style={{ marginLeft: 6 }}>You</span>}
                            <span className="sub">{a.email}{a.phone ? ` · ${a.phone}` : ''}</span></span>
                        </span>
                      </td>
                      <td className="code nowrap" style={{ fontSize: '0.9rem' }}>{a.agentCode}</td>
                      <td>{a.sponsor ? <>{a.sponsor.name}<span className="sub">{a.sponsor.agentCode}</span></> : <span className="muted">Top level</span>}</td>
                      <td>Level {a.depth + 1}</td>
                      <td>{a.downlineCount} <span className="muted small">below</span></td>
                      <td>{a.commissionRate != null ? `${a.commissionRate}%` : <span className="muted">Default</span>}</td>
                      <td><StatusBadge status={a.status} label={humanize(a.status)} />
                        {a.rejectionReason && <span className="sub">{a.rejectionReason}</span>}</td>
                      <td className="actions tight nowrap">
                        {!self && a.status === 'PENDING_APPROVAL' && hasPermission('AGENT_APPROVE') && <>
                          <button className="sm primary" disabled={action.busy} onClick={() => void approve(a)}>Approve</button>
                          <button className="sm danger" onClick={() => setRejecting(a)}>Reject</button>
                        </>}
                        {!self && hasPermission('AGENT_UPDATE') && a.status === 'ACTIVE' && <>
                          <button className="sm ghost" onClick={() => setEditing(a)}><Icon name="edit" size={14} /> Rate</button>
                          <button className="sm" disabled={action.busy} onClick={() => void setActive(a, 'SUSPENDED')}>Suspend</button>
                        </>}
                        {!self && hasPermission('AGENT_UPDATE') && a.status === 'SUSPENDED' && (
                          <button className="sm" disabled={action.busy} onClick={() => void setActive(a, 'ACTIVE')}>Reactivate</button>)}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          <Pagination page={data} onPage={setPage} />
          <p className="muted small">Joined dates: newest {date(data.content[data.content.length - 1]?.createdAt)}.</p>
        </>
      )}

      {creating && <OnboardAgentModal onClose={() => setCreating(false)} onDone={() => { setCreating(false); void reload(); }} />}
      {rejecting && <RejectAgentModal agent={rejecting} onClose={() => setRejecting(null)} onDone={() => { setRejecting(null); void reload(); }} />}
      {editing && <RateModal agent={editing} onClose={() => setEditing(null)} onDone={() => { setEditing(null); void reload(); }} />}
    </section>
  );
}

const EMPTY_AGENT = {
  firstName: '', lastName: '', email: '', phone: '', sponsorUserId: '', commissionRate: '',
  dateOfBirth: '', gender: '', maritalStatus: '', occupation: '', whatsappNo: '', alternateNo: '', preferredLanguage: 'en',
  agentType: '',
};
const EMPTY_AGENT_ADDRESS = {
  line1: '', line2: '', village: '', tehsil: '', city: '', district: '', state: '', postalCode: '', landmark: '',
};

function OnboardAgentModal({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const sponsors = useApiData(() => agentApi.list({ status: 'ACTIVE' }), []);
  const [form, setForm] = useState(EMPTY_AGENT);
  const [address, setAddress] = useState(EMPTY_AGENT_ADDRESS);
  const action = useAction();
  const set = (key: keyof typeof EMPTY_AGENT) =>
    (e: ChangeEvent<HTMLInputElement | HTMLSelectElement>) => setForm({ ...form, [key]: e.target.value });
  const setAddr = (key: keyof typeof EMPTY_AGENT_ADDRESS) =>
    (e: ChangeEvent<HTMLInputElement>) => setAddress({ ...address, [key]: e.target.value });
  // The address is optional, but once started it needs line 1 and state.
  const hasAddress = Object.values(address).some((v) => v.trim());
  const opt = (v: string) => v.trim() || undefined;

  async function submit(e: FormEvent) {
    e.preventDefault();
    const created = await action.run(() => agentApi.create({ firstName: form.firstName.trim(), lastName: opt(form.lastName),
      email: form.email.trim(), phone: opt(form.phone),
      sponsorUserId: form.sponsorUserId ? Number(form.sponsorUserId) : undefined,
      commissionRate: form.commissionRate ? Number(form.commissionRate) : undefined,
      dateOfBirth: form.dateOfBirth || undefined, gender: (form.gender || undefined) as Gender | undefined,
      maritalStatus: (form.maritalStatus || undefined) as MaritalStatus | undefined, occupation: opt(form.occupation),
      whatsappNo: opt(form.whatsappNo), alternateNo: opt(form.alternateNo), preferredLanguage: opt(form.preferredLanguage),
      agentType: (form.agentType || undefined) as AgentType | undefined,
      address: hasAddress ? {
        type: 'HOME', line1: address.line1.trim(), line2: opt(address.line2), village: opt(address.village),
        tehsil: opt(address.tehsil), city: opt(address.city), district: opt(address.district), state: address.state.trim(),
        postalCode: opt(address.postalCode), landmark: opt(address.landmark),
      } : undefined }));
    if (created) {
      toast(created.status === 'ACTIVE' ? `${created.firstName} onboarded (${created.agentCode}) — invitation emailed`
        : `${created.firstName} added; waiting for a manager's approval`);
      onDone();
    }
  }
  return (
    <Modal title="Onboard an agent" onClose={onClose} wide>
      <form onSubmit={submit}>
        <h3>Personal details</h3>
        <div className="grid-3">
          <Field label="First name" required value={form.firstName} onChange={set('firstName')} />
          <Field label="Last name" value={form.lastName} onChange={set('lastName')} />
          <Field label="Date of birth" type="date" value={form.dateOfBirth} onChange={set('dateOfBirth')}
            max={new Date().toISOString().slice(0, 10)} />
          <SelectField label="Gender" value={form.gender} onChange={set('gender')}>
            <option value="">—</option>
            {['MALE', 'FEMALE', 'OTHER'].map((g) => <option key={g} value={g}>{humanize(g)}</option>)}
          </SelectField>
          <SelectField label="Marital status" value={form.maritalStatus} onChange={set('maritalStatus')}>
            <option value="">—</option>
            {['SINGLE', 'MARRIED', 'DIVORCED', 'WIDOWED'].map((m) => <option key={m} value={m}>{humanize(m)}</option>)}
          </SelectField>
          <Field label="Occupation" value={form.occupation} maxLength={100} onChange={set('occupation')} />
        </div>

        <h3>Contact</h3>
        <div className="grid-2">
          <Field label="Email" type="email" required value={form.email} onChange={set('email')}
            hint="The invitation to set a password goes here." />
          <Field label="Mobile" inputMode="tel" value={form.phone} onChange={set('phone')} />
          <Field label="WhatsApp number" inputMode="tel" value={form.whatsappNo} onChange={set('whatsappNo')} />
          <Field label="Alternate number" inputMode="tel" value={form.alternateNo} onChange={set('alternateNo')} />
          <SelectField label="Preferred language" value={form.preferredLanguage} onChange={set('preferredLanguage')}>
            <LanguageOptions current={form.preferredLanguage} />
          </SelectField>
        </div>

        <h3>Address</h3>
        <p className="muted small">Optional. Start with the PIN code: state, district and localities fill in from it.</p>
        <LocationFields value={address} required={hasAddress}
          onChange={(patch) => setAddress({ ...address, ...patch } as typeof EMPTY_AGENT_ADDRESS)} />
        <div className="grid-3">
          <Field label="Address line 1" required={hasAddress} value={address.line1} onChange={setAddr('line1')}
            placeholder="House / plot no., street" />
          <Field label="Address line 2" value={address.line2} onChange={setAddr('line2')} placeholder="Area, colony" />
          <Field label="Landmark" value={address.landmark} onChange={setAddr('landmark')} placeholder="Near…" />
        </div>

        <h3>Network</h3>
        <div className="grid-3">
          <SelectField label="Agent type" value={form.agentType} onChange={set('agentType')}
            hint="What this agent brings to the platform.">
            <option value="">—</option>
            <option value="PLOT_LISTING">Plot listing (brings in land)</option>
            <option value="PLOT_SELLING">Plot selling (brings in buyers)</option>
            <option value="BOTH">Both</option>
          </SelectField>
          <SelectField label="Sponsor" value={form.sponsorUserId} onChange={set('sponsorUserId')}
            hint="Earns an override on this agent's sales.">
            <option value="">{sponsors.data ? 'You / top level' : 'Loading…'}</option>
            {sponsors.data?.content.map((s) => <option key={s.userId} value={s.userId}>{s.firstName} {s.lastName ?? ''} · {s.agentCode}</option>)}
          </SelectField>
          <Field label="Commission rate (%)" type="number" min={0.01} max={100} step="0.01" value={form.commissionRate}
            onChange={set('commissionRate')} hint="Leave empty for the plan default (2%)." />
        </div>
        <Alert kind="info">If you can approve agents in this team the agent is active at once; otherwise a manager approves first.</Alert>
        <ErrorAlert error={action.error} />
        <div className="actions">
          <button type="submit" className="primary" disabled={action.busy}>Onboard agent</button>
          <button type="button" className="ghost" onClick={onClose}>Cancel</button>
        </div>
      </form>
    </Modal>
  );
}

function RejectAgentModal({ agent, onClose, onDone }: { agent: Agent; onClose: () => void; onDone: () => void }) {
  const [reason, setReason] = useState('');
  const action = useAction();
  return (
    <Modal title={`Reject ${agent.firstName}?`} onClose={onClose} footer={<>
      <button className="ghost" onClick={onClose}>Cancel</button>
      <button className="danger" disabled={!reason.trim() || action.busy} onClick={async () => {
        if (await action.run(() => agentApi.reject(agent.userId, reason.trim()))) { toast('Agent rejected'); onDone(); }
      }}>Reject agent</button>
    </>}>
      <p>Rejecting is final; this email address can’t be used for an agent again.</p>
      <TextArea label="Reason" required value={reason} maxLength={500} onChange={(e) => setReason(e.target.value)} />
      <ErrorAlert error={action.error} />
    </Modal>
  );
}

function RateModal({ agent, onClose, onDone }: { agent: Agent; onClose: () => void; onDone: () => void }) {
  const [rate, setRate] = useState(agent.commissionRate != null ? String(agent.commissionRate) : '');
  const action = useAction();
  return (
    <Modal title={`Commission for ${agent.firstName}`} onClose={onClose} footer={<>
      <button className="ghost" onClick={onClose}>Cancel</button>
      <button className="primary" disabled={!(Number(rate) > 0) || action.busy} onClick={async () => {
        if (await action.run(() => agentApi.update(agent.userId, { commissionRate: Number(rate) }))) { toast('Commission rate saved'); onDone(); }
      }}>Save</button>
    </>}>
      <Field label="Commission rate (%)" type="number" min={0.01} max={100} step="0.01" value={rate} onChange={(e) => setRate(e.target.value)}
        hint="Applies to sales registered from now on. The sponsor's override is set by the plan." />
      <Alert kind="info">Commissions accrue when a sale is registered and are paid after finance approval.</Alert>
      <ErrorAlert error={action.error} />
    </Modal>
  );
}
