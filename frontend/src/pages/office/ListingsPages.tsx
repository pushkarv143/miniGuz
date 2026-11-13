import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { listingApi, type ListingStatus, type ManagedListing, type Unit } from '../../api/business';
import { Icon } from '../../components/Icon';
import {
  Alert, Card, EmptyState, ErrorAlert, Fact, Modal, PageHeader, Pagination, Spinner, StatusBadge, Tabs, TextArea, toast,
} from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';
import { useNames } from '../../hooks/useNames';
import { area, date, humanize, inr, inrShort, perGaj, place, priceRange } from '../../lib/format';

type Tab = ListingStatus | '';
const TABS: { value: Tab; label: string }[] = [
  { value: '', label: 'All' },
  { value: 'DRAFT', label: 'Drafts' },
  { value: 'PUBLISHED', label: 'Live' },
  { value: 'PAUSED', label: 'Paused' },
  { value: 'SOLD_OUT', label: 'Sold out' },
  { value: 'CLOSED', label: 'Closed' },
];

const STATUS_LABEL: Record<string, string> = { PUBLISHED: 'Live', SOLD_OUT: 'Sold out' };

export function ListingsPage() {
  const navigate = useNavigate();
  const [status, setStatus] = useState<Tab>('');
  const [page, setPage] = useState(0);
  const { data, error, loading, reload } = useApiData(() => listingApi.manage(status, page), [status, page]);
  const name = useNames(data?.content.flatMap((m) => [m.sellerUserId, m.agentUserId]) ?? []);
  const action = useAction();

  async function quick(m: ManagedListing, verb: 'publish' | 'pause') {
    if (await action.run(() => listingApi.action(m.listing.id, verb))) {
      toast(verb === 'publish' ? `${m.listing.listingCode} is live` : `${m.listing.listingCode} paused`);
      void reload();
    }
  }

  return (
    <section>
      <PageHeader title="Listings" subtitle="What buyers see on the website. Publish drafts, pause listings, change unit prices." />
      <Alert kind="info">New listings are created from a verified plot — open it from the <Link to="/admin/verification">Verification desk</Link> or <Link to="/admin/plots">Plots</Link>.</Alert>
      <Tabs tabs={TABS} value={status} onChange={(v) => { setStatus(v); setPage(0); }} />
      <ErrorAlert error={error ?? action.error} />
      {loading && !data && <Spinner />}
      {data && data.content.length === 0 && <EmptyState icon="tag" title="No listings here">Verified plots become listings once you create one.</EmptyState>}
      {data && data.content.length > 0 && (
        <>
          <div className="table-wrap">
            <table>
              <thead><tr><th>Listing</th><th>Location</th><th>Price</th><th>Units</th><th>Seller</th><th>Agent</th><th>Status</th><th /></tr></thead>
              <tbody>
                {data.content.map((m) => {
                  const l = m.listing;
                  return (
                    <tr key={l.id} className="clickable" onClick={() => navigate(`/admin/listings/${l.id}`)}>
                      <td><Link to={`/admin/listings/${l.id}`} className="strong" onClick={(e) => e.stopPropagation()}>{l.title}</Link>
                        <span className="sub">{l.listingCode} · {m.plotCode} · {l.saleMode === 'SHARED' ? 'Units' : 'Whole plot'}</span></td>
                      <td>{place(l.village, l.district)}</td>
                      <td className="nowrap">{priceRange(l.priceFrom, l.priceTo)}</td>
                      <td>
                        <span className="num">{l.unitsAvailable}/{l.unitsTotal}</span> <span className="muted small">available</span>
                        <div className="progress" style={{ marginTop: 4, width: 90 }}>
                          <span style={{ width: `${l.unitsTotal ? ((l.unitsTotal - l.unitsAvailable) / l.unitsTotal) * 100 : 0}%` }} />
                        </div>
                      </td>
                      <td>{name(m.sellerUserId)}</td>
                      <td>{m.agentUserId ? name(m.agentUserId) : <span className="muted">—</span>}</td>
                      <td><StatusBadge status={l.status} label={STATUS_LABEL[l.status] ?? humanize(l.status)} /></td>
                      <td onClick={(e) => e.stopPropagation()}>
                        {(l.status === 'DRAFT' || l.status === 'PAUSED') && (
                          <button className="sm primary" disabled={action.busy} onClick={() => void quick(m, 'publish')}>Publish</button>)}
                        {l.status === 'PUBLISHED' && <button className="sm" disabled={action.busy} onClick={() => void quick(m, 'pause')}>Pause</button>}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          <Pagination page={data} onPage={setPage} />
        </>
      )}
    </section>
  );
}

export function ListingManagePage() {
  const { id = '' } = useParams();
  const { data: m, error, loading, reload } = useApiData(() => listingApi.manageOne(id), [id]);
  const name = useNames(m ? [m.sellerUserId, m.agentUserId] : []);
  const action = useAction();
  const [closing, setClosing] = useState(false);
  const [reason, setReason] = useState('');

  if (loading && !m) return <Spinner />;
  if (!m) return <><PageHeader title="Listing" back={{ to: '/admin/listings', label: 'Listings' }} /><ErrorAlert error={error} /></>;
  const l = m.listing;
  const open = ['DRAFT', 'PUBLISHED', 'PAUSED'].includes(l.status);
  const committed = l.units.some((u) => u.status !== 'AVAILABLE');
  const verb = async (v: 'publish' | 'pause', done: string) => { if (await action.run(() => listingApi.action(id, v))) { toast(done); void reload(); } };

  return (
    <section>
      <PageHeader back={{ to: '/admin/listings', label: 'Listings' }} title={l.title}
        badge={<StatusBadge status={l.status} label={STATUS_LABEL[l.status] ?? humanize(l.status)} />}
        subtitle={<>{l.listingCode} · <Icon name="pin" size={13} /> {place(l.village, l.district, l.state)}</>}
        actions={<>
          {(l.status === 'PUBLISHED' || l.status === 'SOLD_OUT') && (
            <Link className="button" to={`/plots/${l.id}`} target="_blank"><Icon name="external" /> View on website</Link>)}
          {(l.status === 'DRAFT' || l.status === 'PAUSED') && (
            <button className="primary" disabled={action.busy} onClick={() => void verb('publish', 'Listing is live on the website')}>
              <Icon name="sparkle" /> {l.status === 'DRAFT' ? 'Publish' : 'Resume'}</button>)}
          {l.status === 'PUBLISHED' && <button disabled={action.busy} onClick={() => void verb('pause', 'Listing paused')}>Pause</button>}
          {open && <button className="danger" onClick={() => setClosing(true)}>Close</button>}
        </>} />
      <ErrorAlert error={action.error} />
      {l.status === 'DRAFT' && <Alert kind="info">Draft — buyers can’t see it yet. Check the units and prices, then publish.</Alert>}

      <div className="split">
        <div>
          <Card title="Units" actions={<span className="muted small">{l.unitsAvailable} of {l.unitsTotal} available</span>} flush>
            <div className="table-wrap" style={{ border: 'none', borderRadius: 0 }}>
              <table>
                <thead><tr><th>Unit</th><th>Area</th><th>Price</th><th>Per gaj</th><th>Status</th><th /></tr></thead>
                <tbody>{l.units.map((u) => <UnitRow key={u.id} listingId={id} unit={u} onSaved={reload} />)}</tbody>
              </table>
            </div>
          </Card>
          {l.description && <Card title="Description"><p style={{ whiteSpace: 'pre-line', margin: 0 }}>{l.description}</p></Card>}
        </div>
        <aside>
          <Card title="Summary">
            <div className="fact-grid">
              <Fact label="Sale">{l.saleMode === 'SHARED' ? 'Split into units' : 'Whole plot'}</Fact>
              <Fact label="Price">{priceRange(l.priceFrom, l.priceTo)}</Fact>
              <Fact label="Land">{area(l.areaSqM)}</Fact>
              <Fact label="Token">{l.tokenPercent}%</Fact>
              <Fact label="Type">{humanize(l.plotType)}</Fact>
              <Fact label="Published">{date(l.publishedAt)}</Fact>
            </div>
          </Card>
          <Card title="People">
            <dl className="facts">
              <dt>Seller</dt><dd>{name(m.sellerUserId)}</dd>
              <dt>Agent</dt><dd>{m.agentUserId ? name(m.agentUserId) : '—'}</dd>
              <dt>Plot</dt><dd><Link to={`/admin/plots/${m.plotId}`}>{m.plotCode}</Link></dd>
              <dt>Created</dt><dd>{date(m.createdAt)}</dd>
            </dl>
          </Card>
        </aside>
      </div>

      {closing && (
        <Modal title="Close this listing?" onClose={() => setClosing(false)} footer={<>
          <button className="ghost" onClick={() => setClosing(false)}>Keep it open</button>
          <button className="danger" disabled={action.busy || committed} onClick={async () => {
            if (await action.run(() => listingApi.action(id, 'close', reason.trim() || undefined))) {
              setClosing(false); toast('Listing closed'); void reload();
            }
          }}>Close listing</button>
        </>}>
          {committed
            ? <Alert kind="warning">Some units are held, booked or sold. Cancel those bookings first — a listing with sold units can only be paused.</Alert>
            : <p>The listing leaves the website and the plot goes back to <strong>Verified</strong>, so a new listing can be made later.</p>}
          <TextArea label="Reason (optional)" value={reason} maxLength={500} onChange={(e) => setReason(e.target.value)} />
          <ErrorAlert error={action.error} />
        </Modal>
      )}
    </section>
  );
}

function UnitRow({ listingId, unit: u, onSaved }: { listingId: string; unit: Unit; onSaved: () => void }) {
  const [editing, setEditing] = useState(false);
  const [price, setPrice] = useState(String(u.price));
  const action = useAction();
  return (
    <tr>
      <td className="strong">{u.label}<span className="sub">Unit {u.unitNo}</span></td>
      <td className="nowrap">{area(u.areaSqM)}<span className="sub">{Math.round(u.areaSqM)} sq m</span></td>
      <td className="nowrap">
        {editing ? (
          <span className="input-group" style={{ maxWidth: 220 }}>
            <input type="number" min={1} aria-label={`New price for ${u.label}`} value={price} onChange={(e) => setPrice(e.target.value)} />
            <button className="primary sm" disabled={action.busy || !(Number(price) > 0)} onClick={async () => {
              if (await action.run(() => listingApi.reprice(listingId, u.id, Number(price)))) { setEditing(false); toast('Price updated'); onSaved(); }
            }}>Save</button>
          </span>
        ) : <>{inr(u.price)}<span className="sub">{inrShort(u.price)}</span></>}
        <ErrorAlert error={action.error} />
      </td>
      <td className="nowrap muted small">{perGaj(u.price, u.areaSqM)}</td>
      <td><StatusBadge status={u.status} label={humanize(u.status)} /></td>
      <td>{u.status === 'AVAILABLE' && !editing && (
        <button className="sm ghost" onClick={() => setEditing(true)}><Icon name="edit" size={14} /> Re-price</button>)}
        {editing && <button className="sm ghost" onClick={() => { setEditing(false); setPrice(String(u.price)); }}>Cancel</button>}</td>
    </tr>
  );
}
