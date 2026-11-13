import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { listingApi, type Inquiry, type LeadStatus, type Listing } from '../../api/business';
import { useAuth } from '../../auth/AuthContext';
import { Can } from '../../auth/Can';
import { Icon } from '../../components/Icon';
import { CustomerPicker, ListingUnitPicker, StaffPicker, type PickedCustomer } from '../../components/office/Pickers';
import { ErrorAlert, Modal, PageHeader, Spinner, TextArea, toast } from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';
import { useNames } from '../../hooks/useNames';
import { relative } from '../../lib/format';
import './sales.css';

const COLUMNS: { status: LeadStatus; title: string; next?: LeadStatus; nextLabel?: string }[] = [
  { status: 'NEW', title: 'New', next: 'CONTACTED', nextLabel: 'Mark contacted' },
  { status: 'CONTACTED', title: 'Contacted', next: 'CLOSED', nextLabel: 'Close lead' },
  { status: 'CLOSED', title: 'Closed', next: 'NEW', nextLabel: 'Reopen' },
];

export function LeadsPage() {
  const { user } = useAuth();
  const [params, setParams] = useSearchParams();
  const { data, error, loading, reload } = useApiData(() => listingApi.leads(), []);
  const [search, setSearch] = useState('');
  const [mineOnly, setMineOnly] = useState(false);
  const [logging, setLogging] = useState(() => params.get('new') === '1' || params.has('customer'));
  const [reassigning, setReassigning] = useState<Inquiry | null>(null);
  const leads = data?.content ?? [];
  const name = useNames(leads.map((l) => l.assignedToUserId));

  const visible = useMemo(() => {
    const q = search.trim().toLowerCase();
    return leads.filter((l) => (!mineOnly || l.assignedToUserId === user?.id)
      && (!q || [l.customerName, l.customerPhone, l.listingTitle, l.listingCode, l.message]
        .some((v) => v?.toLowerCase().includes(q))));
  }, [leads, search, mineOnly, user?.id]);

  const closeLogModal = () => {
    setLogging(false);
    if (params.has('new') || params.has('customer')) setParams({}, { replace: true });
  };

  return (
    <section>
      <PageHeader title="Leads"
        subtitle="Website enquiries and walk-ins. Call the customer, then book a unit for them or close the lead."
        actions={<Can permission="LEAD_CREATE">
          <button className="primary" onClick={() => setLogging(true)}><Icon name="plus" size={16} /> Log walk-in lead</button>
        </Can>} />

      <div className="filters">
        <label className="field"><span>Search</span>
          <input type="search" placeholder="Name, phone, plot…" value={search} onChange={(e) => setSearch(e.target.value)} /></label>
        <label className="checkbox" style={{ marginBottom: '0.6rem' }}>
          <input type="checkbox" checked={mineOnly} onChange={(e) => setMineOnly(e.target.checked)} /> Only my leads
        </label>
      </div>

      {loading && <Spinner />}
      <ErrorAlert error={error} />
      {data && (
        <div className="kanban">
          {COLUMNS.map((col) => {
            const cards = visible.filter((l) => l.status === col.status);
            return (
              <div key={col.status} className={`kanban-col drop-${col.status.toLowerCase()}`} aria-label={`${col.title} leads`}>
                <h3><span>{col.title}</span><span>{cards.length}</span></h3>
                {cards.map((l) => (
                  <LeadCard key={l.id} lead={l} column={col} assignee={l.assignedToUserId ? name(l.assignedToUserId) : 'Unassigned'}
                    onChanged={reload} onReassign={() => setReassigning(l)} />
                ))}
                {cards.length === 0 && <p className="muted small center">No leads here.</p>}
              </div>
            );
          })}
        </div>
      )}

      {logging && <LogLeadModal onClose={closeLogModal} onLogged={() => { closeLogModal(); void reload(); }}
        prefill={params.get('customer') ? { userId: Number(params.get('customer')), name: params.get('name') ?? `Customer #${params.get('customer')}` } : null} />}
      {reassigning && <ReassignModal lead={reassigning} onClose={() => setReassigning(null)}
        onDone={() => { setReassigning(null); void reload(); }} />}
    </section>
  );
}

function LeadCard({ lead: l, column, assignee, onChanged, onReassign }: {
  lead: Inquiry; column: (typeof COLUMNS)[number]; assignee: string; onChanged: () => void; onReassign: () => void;
}) {
  const action = useAction();
  const bookLink = `/admin/bookings/new?${new URLSearchParams({
    customer: String(l.customerUserId ?? ''), name: l.customerName ?? '', listing: l.listingId })}`;
  return (
    <article className="kanban-card">
      <div className="lead-head">
        <div>
          <strong>{l.customerName ?? `Customer #${l.customerUserId}`}</strong>
          {l.customerPhone && <div><a href={`tel:${l.customerPhone}`} className="small"><Icon name="phone" size={13} /> {l.customerPhone}</a></div>}
        </div>
        <span className="meta">{relative(l.createdAt)}</span>
      </div>
      <p className="lead-msg">{l.message}</p>
      <div className="meta"><Link to={`/plots/${l.listingId}`} target="_blank">{l.listingTitle}</Link> · {l.listingCode}</div>
      <div className="meta">Owner: {assignee}</div>
      <ErrorAlert error={action.error} />
      <div className="actions">
        {column.next && <Can permission="LEAD_UPDATE">
          <button className="sm" disabled={action.busy} onClick={async () => {
            if (await action.run(() => listingApi.updateLead(l.id, column.next!))) {
              toast(`Lead moved to ${column.next!.toLowerCase()}`);
              onChanged();
            }
          }}>{column.nextLabel}</button>
        </Can>}
        <Can permission="LEAD_ASSIGN"><button className="sm ghost" onClick={onReassign}>Reassign</button></Can>
        {l.status !== 'CLOSED' && l.customerUserId && <Can permission="BOOKING_CREATE">
          <Link className="button sm primary" to={bookLink}>Book unit</Link>
        </Can>}
      </div>
    </article>
  );
}

function LogLeadModal({ prefill, onClose, onLogged }: {
  prefill: PickedCustomer | null; onClose: () => void; onLogged: () => void;
}) {
  const [customer, setCustomer] = useState<PickedCustomer | null>(prefill);
  const [listing, setListing] = useState<Listing | null>(null);
  const [message, setMessage] = useState('');
  const action = useAction();

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!customer || !listing) return;
    if (await action.run(() => listingApi.logLead({ listingId: listing.id, customerUserId: customer.userId, message: message.trim() }))) {
      toast('Lead logged and assigned to you');
      onLogged();
    }
  }

  return (
    <Modal title="Log a walk-in or phone lead" onClose={onClose} wide
      footer={<>
        <button type="button" onClick={onClose}>Cancel</button>
        <button type="submit" form="log-lead" className="primary" disabled={!customer || !listing || !message.trim() || action.busy}>Log lead</button>
      </>}>
      <form id="log-lead" onSubmit={submit}>
        <CustomerPicker value={customer} onChange={setCustomer} />
        <ListingUnitPicker listing={listing} unit={null} onChange={(l) => setListing(l)} />
        <TextArea label="What does the customer want?" required value={message} maxLength={2000}
          placeholder="Visited the office, wants a 100 gaj east-facing plot, budget ₹10 L, site visit on Sunday"
          onChange={(e) => setMessage(e.target.value)} />
        <p className="muted small">The lead is assigned to you, in your team and branch.</p>
        <ErrorAlert error={action.error} />
      </form>
    </Modal>
  );
}

function ReassignModal({ lead, onClose, onDone }: { lead: Inquiry; onClose: () => void; onDone: () => void }) {
  const [assignee, setAssignee] = useState<number | ''>(lead.assignedToUserId ?? '');
  const action = useAction();
  useEffect(() => { setAssignee(lead.assignedToUserId ?? ''); }, [lead]);
  return (
    <Modal title={`Reassign lead from ${lead.customerName ?? 'customer'}`} onClose={onClose}
      footer={<>
        <button onClick={onClose}>Cancel</button>
        <button className="primary" disabled={!assignee || action.busy} onClick={async () => {
          if (assignee && await action.run(() => listingApi.updateLead(lead.id, { assignedToUserId: assignee }))) {
            toast('Lead reassigned');
            onDone();
          }
        }}>Reassign</button>
      </>}>
      <StaffPicker value={assignee} onChange={setAssignee} permission="LEAD_VIEW" label="New owner" />
      <p className="muted small">Only colleagues who can see leads are listed.</p>
      <ErrorAlert error={action.error} />
    </Modal>
  );
}
