import { useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  careApi, portfolioApi, rewardApi, type CareContract, type Inspection, type ResaleRequest,
} from '../../api/business';
import { Can } from '../../auth/Can';
import { Icon } from '../../components/Icon';
import { CustomerPicker, StaffPicker, type PickedCustomer } from '../../components/office/Pickers';
import {
  Alert, Card, EmptyState, ErrorAlert, Field, Modal, PageHeader, SelectField, Spinner, StatusBadge, Tabs, TextArea, toast,
} from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';
import { useBlobUrl } from '../../hooks/useBlobUrl';
import { useNames } from '../../hooks/useNames';
import { date, humanize, inr, place, relative, today } from '../../lib/format';
import './sales.css';

/* --- Property care ----------------------------------------------------------- */

type CareTab = 'PENDING' | 'ACTIVE' | 'OVERDUE' | 'ALL';
const CARE_TABS: { value: CareTab; label: string }[] = [
  { value: 'PENDING', label: 'To activate' }, { value: 'ACTIVE', label: 'Active' },
  { value: 'OVERDUE', label: 'Visit overdue' }, { value: 'ALL', label: 'All' },
];

export function OfficeCarePage() {
  const [params, setParams] = useSearchParams();
  const tab = (params.get('tab') ?? 'PENDING') as CareTab;
  const { data, error, loading, reload } = useApiData(() => careApi.list(
    tab === 'OVERDUE' ? { overdue: true } : tab === 'ALL' ? {} : { status: tab }), [tab]);
  const rows = data?.content ?? [];
  const name = useNames(rows.flatMap((c) => [c.customerUserId, c.inspectorUserId]));
  const [modal, setModal] = useState<{ kind: 'activate' | 'inspect' | 'cancel'; contract: CareContract } | null>(null);
  const [open, setOpen] = useState<string | null>(null);

  return (
    <section>
      <PageHeader title="Property care" subtitle="Owners pay us to visit their land, check the boundary and report encroachment with photos." />
      <Tabs tabs={CARE_TABS} value={tab} onChange={(v) => setParams({ tab: v })} />
      {loading && <Spinner />}
      <ErrorAlert error={error} />
      {data && rows.length === 0 && <EmptyState icon="leaf" title="No contracts here">
        {tab === 'PENDING' ? 'New care requests from owners appear here for activation.' : 'Nothing matches this filter.'}</EmptyState>}
      <div className="stack">
        {rows.map((c) => (
          <article key={c.id} className={`card care-card ${c.inspectionOverdue ? 'overdue' : ''}`} style={{ marginBottom: 0 }}>
            <div className="card-header">
              <div>
                <h3 style={{ margin: 0 }}>{c.plotTitle ?? c.plotCode} <StatusBadge status={c.status} /></h3>
                <span className="muted small">{c.plotCode} · {place(c.village, c.district)} · {humanize(c.plan)} plan · {inr(c.annualPrice)}/year</span>
              </div>
              <div className="actions tight">
                {c.status === 'PENDING' && <Can permission="CARE_MANAGE">
                  <button className="primary sm" onClick={() => setModal({ kind: 'activate', contract: c })}>Activate</button></Can>}
                {c.status === 'ACTIVE' && <Can permission="CARE_INSPECT">
                  <button className="primary sm" onClick={() => setModal({ kind: 'inspect', contract: c })}><Icon name="camera" size={15} /> Record visit</button></Can>}
                {(c.status === 'PENDING' || c.status === 'ACTIVE') && <Can permission="CARE_MANAGE">
                  <button className="sm danger" onClick={() => setModal({ kind: 'cancel', contract: c })}>Cancel</button></Can>}
                <button className="sm ghost" onClick={() => setOpen(open === c.id ? null : c.id)}>{open === c.id ? 'Hide visits' : 'Visits'}</button>
              </div>
            </div>
            <div className="fact-grid">
              <div className="fact"><span>Owner</span><strong>{name(c.customerUserId)}</strong></div>
              <div className="fact"><span>Inspector</span><strong>{c.inspectorUserId ? name(c.inspectorUserId) : 'Not assigned'}</strong></div>
              <div className="fact"><span>Next visit</span><strong className={c.inspectionOverdue ? 'overdue-text' : ''}>
                {c.nextInspectionDue ? `${date(c.nextInspectionDue)}${c.inspectionOverdue ? ' (overdue)' : ''}` : '—'}</strong></div>
              <div className="fact"><span>Contract</span><strong>{c.startDate ? `${date(c.startDate)} – ${date(c.endDate)}` : 'Not started'}</strong></div>
            </div>
            {open === c.id && <Visits contractId={c.id} />}
          </article>
        ))}
      </div>
      {modal?.kind === 'activate' && <ActivateCare contract={modal.contract} onClose={() => setModal(null)} onDone={() => { setModal(null); void reload(); }} />}
      {modal?.kind === 'inspect' && <RecordInspection contract={modal.contract} onClose={() => setModal(null)} onDone={() => { setModal(null); void reload(); }} />}
      {modal?.kind === 'cancel' && <CancelCare contract={modal.contract} onClose={() => setModal(null)} onDone={() => { setModal(null); void reload(); }} />}
    </section>
  );
}

function Visits({ contractId }: { contractId: string }) {
  const { data, error, loading } = useApiData(() => careApi.get(contractId), [contractId]);
  const name = useNames((data?.inspections ?? []).map((i) => i.inspectorUserId));
  if (loading) return <Spinner />;
  if (error) return <ErrorAlert error={error} />;
  const visits = data?.inspections ?? [];
  if (visits.length === 0) return <p className="muted small" style={{ marginTop: '0.75rem' }}>No visits recorded yet.</p>;
  return (
    <div style={{ marginTop: '0.75rem' }}>
      {visits.map((v) => <VisitRow key={v.id} contractId={contractId} visit={v} inspector={name(v.inspectorUserId)} />)}
    </div>
  );
}

function VisitRow({ contractId, visit: v, inspector }: { contractId: string; visit: Inspection; inspector: string }) {
  const photo = useBlobUrl(v.hasPhoto ? careApi.photoUrl(contractId, v.id) : null);
  return (
    <div className="inspection-row">
      {v.hasPhoto && (photo ? <a href={photo} target="_blank" rel="noreferrer"><img className="photo-thumb" src={photo} alt="Site photo" /></a>
        : <div className="photo-thumb" />)}
      <div>
        <strong>{date(v.inspectedOn)}</strong> <span className="muted small">by {inspector}</span>
        <div className="chips" style={{ margin: '0.3rem 0' }}>
          <span className={`badge ${v.boundaryIntact ? 'tone-green' : 'tone-red'}`}>{v.boundaryIntact ? 'Boundary intact' : 'Boundary damaged'}</span>
          <span className={`badge ${v.encroachmentFound ? 'tone-red' : 'tone-green'}`}>{v.encroachmentFound ? 'Encroachment found' : 'No encroachment'}</span>
        </div>
        <p className="small" style={{ margin: 0 }}>{v.remarks}</p>
      </div>
    </div>
  );
}

function ActivateCare({ contract, onClose, onDone }: { contract: CareContract; onClose: () => void; onDone: () => void }) {
  const [inspector, setInspector] = useState<number | ''>('');
  const [start, setStart] = useState(today());
  const action = useAction();
  return (
    <Modal title={`Activate care for ${contract.plotCode}`} onClose={onClose}
      footer={<>
        <button onClick={onClose}>Cancel</button>
        <button className="primary" disabled={!inspector || action.busy} onClick={async () => {
          if (inspector && await action.run(() => careApi.activate(contract.id, inspector, start))) { toast('Care activated'); onDone(); }
        }}>Activate</button>
      </>}>
      <p className="muted small">Confirm the annual fee of {inr(contract.annualPrice)} is collected, then choose who visits the land.</p>
      <StaffPicker value={inspector} onChange={setInspector} permission="CARE_INSPECT" label="Inspector" />
      <Field label="Start date" type="date" required value={start} onChange={(e) => setStart(e.target.value)} />
      <ErrorAlert error={action.error} />
    </Modal>
  );
}

function RecordInspection({ contract, onClose, onDone }: { contract: CareContract; onClose: () => void; onDone: () => void }) {
  const [form, setForm] = useState({ inspectedOn: today(), boundaryIntact: true, encroachmentFound: false, remarks: '' });
  const [coords, setCoords] = useState<{ latitude: number; longitude: number } | null>(null);
  const [photo, setPhoto] = useState<File | undefined>();
  const action = useAction();

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (await action.run(() => careApi.inspect(contract.id, { ...form, remarks: form.remarks.trim(), ...(coords ?? {}) }, photo))) {
      toast('Visit recorded; the owner is notified');
      onDone();
    }
  }

  return (
    <Modal title={`Site visit: ${contract.plotCode}`} onClose={onClose}
      footer={<>
        <button onClick={onClose}>Cancel</button>
        <button type="submit" form="inspection" className="primary" disabled={!form.remarks.trim() || action.busy}>Save visit</button>
      </>}>
      <form id="inspection" onSubmit={submit}>
        <Field label="Visited on" type="date" required max={today()} value={form.inspectedOn}
          onChange={(e) => setForm({ ...form, inspectedOn: e.target.value })} />
        <label className="checkbox"><input type="checkbox" checked={form.boundaryIntact}
          onChange={(e) => setForm({ ...form, boundaryIntact: e.target.checked })} /> Boundary / fencing intact</label>
        <label className="checkbox"><input type="checkbox" checked={form.encroachmentFound}
          onChange={(e) => setForm({ ...form, encroachmentFound: e.target.checked })} /> Encroachment found</label>
        <TextArea label="Remarks" required maxLength={2000} value={form.remarks} onChange={(e) => setForm({ ...form, remarks: e.target.value })}
          placeholder="Boundary stones in place, land clean, neighbour's cattle shed 2 m inside the east side…" />
        <label className="field"><span>Photo (JPEG / PNG, 10 MB)</span>
          <input type="file" accept="image/*" capture="environment" onChange={(e) => setPhoto(e.target.files?.[0])} /></label>
        <div className="actions">
          <button type="button" className="sm" onClick={() => navigator.geolocation?.getCurrentPosition(
            (p) => setCoords({ latitude: Number(p.coords.latitude.toFixed(6)), longitude: Number(p.coords.longitude.toFixed(6)) }),
            () => toast('Location not available'))}><Icon name="pin" size={14} /> Use my location</button>
          {coords && <span className="muted small">{coords.latitude}, {coords.longitude}</span>}
        </div>
        {form.encroachmentFound && <Alert kind="warning">The owner gets an SMS about the encroachment.</Alert>}
        <ErrorAlert error={action.error} />
      </form>
    </Modal>
  );
}

function CancelCare({ contract, onClose, onDone }: { contract: CareContract; onClose: () => void; onDone: () => void }) {
  const [reason, setReason] = useState('');
  const action = useAction();
  return (
    <Modal title={`Cancel care for ${contract.plotCode}?`} onClose={onClose}
      footer={<>
        <button onClick={onClose}>Back</button>
        <button className="danger" disabled={!reason.trim() || action.busy} onClick={async () => {
          if (await action.run(() => careApi.cancel(contract.id, reason.trim()))) { toast('Care cancelled'); onDone(); }
        }}>Cancel contract</button>
      </>}>
      <TextArea label="Reason" required maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
      <ErrorAlert error={action.error} />
    </Modal>
  );
}

/* --- Resale & valuations -------------------------------------------------------- */

const NEXT_RESALE: Record<ResaleRequest['status'], { to: ResaleRequest['status']; label: string } | null> = {
  OPEN: { to: 'IN_PROGRESS', label: 'Start working' }, IN_PROGRESS: { to: 'CLOSED', label: 'Close' }, CLOSED: null,
};

export function ResalePage() {
  const { data, error, loading, reload } = useApiData(portfolioApi.resaleRequests, []);
  const name = useNames((data ?? []).map((r) => r.customerUserId));
  const [valuing, setValuing] = useState(false);
  const action = useAction();
  return (
    <section>
      <PageHeader title="Resale & valuation" subtitle="Owners who bought through us ask us to resell. Valuations update every owner's portfolio."
        actions={<button onClick={() => setValuing(true)}><Icon name="trend" size={16} /> Record valuation</button>} />
      <ErrorAlert error={action.error} />
      {loading && <Spinner />}
      <ErrorAlert error={error} />
      {data && data.length === 0 && <EmptyState icon="trend" title="No open resale requests">Owners ask for resale from their portfolio.</EmptyState>}
      {data && data.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead><tr><th>Owner</th><th className="right">Asking price</th><th>Note</th><th>Status</th><th>Requested</th><th /></tr></thead>
            <tbody>{data.map((r) => {
              const next = NEXT_RESALE[r.status];
              return (
                <tr key={r.id}>
                  <td>{name(r.customerUserId)}<span className="sub">Booking #{r.bookingId}</span></td>
                  <td className="right num">{inr(r.askingPrice)}</td>
                  <td className="small">{r.note ?? <span className="muted">—</span>}</td>
                  <td><StatusBadge status={r.status} /></td>
                  <td>{relative(r.createdAt)}</td>
                  <td>{next && <button className="sm" disabled={action.busy} onClick={async () => {
                    if (await action.run(() => portfolioApi.updateResale(r.id, next.to))) { toast(`Request ${humanize(next.to).toLowerCase()}`); void reload(); }
                  }}>{next.label}</button>}</td>
                </tr>
              );
            })}</tbody>
          </table>
        </div>
      )}
      {valuing && <ValuationModal onClose={() => setValuing(false)} />}
    </section>
  );
}

function ValuationModal({ onClose }: { onClose: () => void }) {
  const [form, setForm] = useState({ plotId: '', value: '', valuedOn: today(), source: 'MARKET_SURVEY', note: '' });
  const action = useAction();
  return (
    <Modal title="Record a plot valuation" onClose={onClose}
      footer={<>
        <button onClick={onClose}>Cancel</button>
        <button className="primary" disabled={!form.plotId.trim() || !form.value || action.busy} onClick={async () => {
          if (await action.run(() => portfolioApi.value(form.plotId.trim(), Number(form.value), form.valuedOn, form.source, form.note || undefined))) {
            toast('Valuation recorded'); onClose();
          }
        }}>Save</button>
      </>}>
      <Alert kind="info">Easier from the plot page: open the plot under Plots and use “Record valuation”. Here you need the plot's id.</Alert>
      <Field label="Plot id" required placeholder="3f1c…-…" value={form.plotId} onChange={(e) => setForm({ ...form, plotId: e.target.value })} />
      <div className="grid-2">
        <Field label="Market value of the whole plot (₹)" type="number" min={1} required value={form.value}
          onChange={(e) => setForm({ ...form, value: e.target.value })} />
        <Field label="Valued on" type="date" max={today()} value={form.valuedOn} onChange={(e) => setForm({ ...form, valuedOn: e.target.value })} />
      </div>
      <SelectField label="Source" value={form.source} onChange={(e) => setForm({ ...form, source: e.target.value })}>
        <option value="MARKET_SURVEY">Market survey</option><option value="GOVERNMENT_RATE">Government (circle) rate</option>
        <option value="MANUAL">Manual estimate</option>
      </SelectField>
      <Field label="Note" maxLength={500} value={form.note} onChange={(e) => setForm({ ...form, note: e.target.value })} />
      <ErrorAlert error={action.error} />
    </Modal>
  );
}

/* --- Rewards ----------------------------------------------------------------------- */

export function OfficeRewardsPage() {
  const campaigns = useApiData(rewardApi.campaigns, []);
  const [form, setForm] = useState({ name: '', category: 'FESTIVE', amount: '', startsOn: today(), endsOn: '', validDays: '365' });
  const [granting, setGranting] = useState<number | null>(null);
  const [redeeming, setRedeeming] = useState(false);
  const action = useAction();
  const running = (c: { startsOn: string; endsOn: string }) => c.startsOn <= today() && today() <= c.endsOn;

  return (
    <section>
      <PageHeader title="Rewards" subtitle="Bonus campaigns (festive offers, loyalty) and redemption of customer credits. Referral rewards are automatic."
        actions={<button onClick={() => setRedeeming(true)}><Icon name="gift" size={16} /> Redeem a reward</button>} />
      <div className="split">
        <Card title="Campaigns" flush>
          {campaigns.loading && <Spinner />}
          <ErrorAlert error={campaigns.error} />
          {campaigns.data?.length === 0 && <EmptyState icon="gift" title="No campaigns yet">Create one on the right.</EmptyState>}
          {(campaigns.data?.length ?? 0) > 0 && (
            <div className="table-wrap" style={{ border: 'none', borderRadius: 0 }}>
              <table>
                <thead><tr><th>Campaign</th><th className="right">Credit</th><th>Runs</th><th /></tr></thead>
                <tbody>{campaigns.data?.map((c) => (
                  <tr key={c.id}>
                    <td><strong>{c.name}</strong><span className="sub">{humanize(c.category)}</span></td>
                    <td className="right num">{inr(c.amount)}</td>
                    <td>{date(c.startsOn)} – {date(c.endsOn)} {running(c) && <span className="badge tone-green">Running</span>}</td>
                    <td>{running(c) && <button className="sm" onClick={() => setGranting(c.id)}>Grant</button>}</td>
                  </tr>
                ))}</tbody>
              </table>
            </div>
          )}
        </Card>
        <Card title="New campaign">
          <form onSubmit={async (e) => {
            e.preventDefault();
            if (await action.run(() => rewardApi.createCampaign({ name: form.name.trim(), category: form.category.trim(),
              amount: Number(form.amount), startsOn: form.startsOn, endsOn: form.endsOn, validDays: Number(form.validDays) || undefined }))) {
              toast('Campaign created');
              setForm({ ...form, name: '', amount: '', endsOn: '' });
              void campaigns.reload();
            }
          }}>
            <Field label="Name" required maxLength={100} placeholder="Diwali bonus 2026" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
            <div className="grid-2">
              <Field label="Category" required maxLength={30} value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value.toUpperCase() })} />
              <Field label="Credit (₹)" type="number" min={1} required value={form.amount} onChange={(e) => setForm({ ...form, amount: e.target.value })} />
              <Field label="Starts" type="date" required value={form.startsOn} onChange={(e) => setForm({ ...form, startsOn: e.target.value })} />
              <Field label="Ends" type="date" required min={form.startsOn} value={form.endsOn} onChange={(e) => setForm({ ...form, endsOn: e.target.value })} />
            </div>
            <Field label="Credit valid for (days)" type="number" min={1} value={form.validDays} onChange={(e) => setForm({ ...form, validDays: e.target.value })} />
            <ErrorAlert error={action.error} />
            <button type="submit" className="primary" disabled={action.busy}>Create campaign</button>
          </form>
        </Card>
      </div>
      {granting != null && <GrantModal campaignId={granting} onClose={() => setGranting(null)} />}
      {redeeming && <RedeemModal onClose={() => setRedeeming(false)} />}
    </section>
  );
}

function GrantModal({ campaignId, onClose }: { campaignId: number; onClose: () => void }) {
  const [customer, setCustomer] = useState<PickedCustomer | null>(null);
  const action = useAction();
  return (
    <Modal title="Grant a bonus" onClose={onClose}
      footer={<>
        <button onClick={onClose}>Cancel</button>
        <button className="primary" disabled={!customer || action.busy} onClick={async () => {
          if (customer && await action.run(() => rewardApi.grant(campaignId, customer.userId))) { toast(`Bonus granted to ${customer.name}`); onClose(); }
        }}>Grant</button>
      </>}>
      <CustomerPicker value={customer} onChange={setCustomer} />
      <p className="muted small">Each customer can get a campaign's bonus once. They are notified by email.</p>
      <ErrorAlert error={action.error} />
    </Modal>
  );
}

function RedeemModal({ onClose }: { onClose: () => void }) {
  const [rewardId, setRewardId] = useState('');
  const [reference, setReference] = useState('');
  const action = useAction();
  return (
    <Modal title="Redeem a customer reward" onClose={onClose}
      footer={<>
        <button onClick={onClose}>Cancel</button>
        <button className="primary" disabled={!rewardId || !reference.trim() || action.busy} onClick={async () => {
          if (await action.run(() => rewardApi.redeem(Number(rewardId), reference.trim()))) { toast('Reward redeemed'); onClose(); }
        }}>Redeem</button>
      </>}>
      <p className="muted small">Use when a customer's credit is applied (e.g. against a care plan or registry charges). The customer can see the reward id in their app.</p>
      <div className="grid-2">
        <Field label="Reward id" type="number" required value={rewardId} onChange={(e) => setRewardId(e.target.value)} />
        <Field label="Applied to (reference)" required maxLength={100} placeholder="BKG-26-000012 registry charges" value={reference}
          onChange={(e) => setReference(e.target.value)} />
      </div>
      <ErrorAlert error={action.error} />
    </Modal>
  );
}
