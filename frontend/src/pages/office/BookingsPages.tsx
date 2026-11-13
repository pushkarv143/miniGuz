import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import {
  actionKey, bookingApi, COUNTER_METHODS, customerApi, listingApi, type Booking, type BookingStatus, type CounterMethod,
  type Listing, type Unit,
} from '../../api/business';
import { useAuth } from '../../auth/AuthContext';
import { Can } from '../../auth/Can';
import { Icon } from '../../components/Icon';
import { CustomerPicker, ListingUnitPicker, type PickedCustomer } from '../../components/office/Pickers';
import {
  Alert, Card, EmptyState, ErrorAlert, Field, Modal, PageHeader, Pagination, SelectField, Spinner, StatusBadge, Steps,
  Tabs, TextArea, toast,
} from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';
import { useNames } from '../../hooks/useNames';
import { area, date, dateTime, humanize, inr, place, today } from '../../lib/format';
import { channelOf, counterReference, HoldCountdown, METHOD_LABEL, mmss, useSecondsLeft } from './salesShared';
import './sales.css';

const STATUS_TABS: { value: BookingStatus | ''; label: string }[] = [
  { value: '', label: 'All' }, { value: 'HELD', label: 'On hold' }, { value: 'BOOKED', label: 'Token paid' },
  { value: 'PAID', label: 'Fully paid' }, { value: 'REGISTERED', label: 'Registered' },
  { value: 'CANCELLED', label: 'Cancelled' }, { value: 'EXPIRED', label: 'Expired' },
];

/* --- Bookings list -------------------------------------------------------- */

export function OfficeBookingsPage() {
  const [params, setParams] = useSearchParams();
  const status = (params.get('status') ?? '') as BookingStatus | '';
  const [page, setPage] = useState(0);
  const navigate = useNavigate();
  const { data, error, loading } = useApiData(() => bookingApi.list(status, page), [status, page]);
  const rows = data?.content ?? [];
  const name = useNames(rows.flatMap((b) => [b.buyerUserId, b.agentUserId]));

  return (
    <section>
      <PageHeader title="Bookings" subtitle="Reservations, payments and registry for every unit sold through the office or online."
        actions={<Can permission="BOOKING_CREATE">
          <Link className="button primary" to="/admin/bookings/new"><Icon name="plus" size={16} /> Book for a customer</Link>
        </Can>} />
      <Tabs tabs={STATUS_TABS} value={status} onChange={(v) => { setPage(0); setParams(v ? { status: v } : {}); }} />
      {loading && <Spinner />}
      <ErrorAlert error={error} />
      {data && rows.length === 0 && (
        <EmptyState icon="receipt" title="No bookings here">
          {status ? `No booking is ${humanize(status).toLowerCase()} right now.` : 'Bookings made online or at the office show up here.'}
        </EmptyState>
      )}
      {rows.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead><tr><th>Booking</th><th>Customer</th><th>Plot / unit</th><th className="right">Price</th>
              <th className="right">Paid</th><th className="right">Balance</th><th>Agent</th><th>Status</th></tr></thead>
            <tbody>
              {rows.map((b) => (
                <tr key={b.id} className="clickable" onClick={() => navigate(`/admin/bookings/${b.id}`)}>
                  <td><Link to={`/admin/bookings/${b.id}`} onClick={(e) => e.stopPropagation()}>{b.bookingNo}</Link>
                    <span className="sub">{dateTime(b.createdAt)}</span></td>
                  <td>{name(b.buyerUserId)}</td>
                  <td>{b.listingTitle}<span className="sub">{b.unitLabel} · {area(b.unitAreaSqM)}</span></td>
                  <td className="right num">{inr(b.unitPrice)}</td>
                  <td className="right num">{inr(b.amountPaid)}</td>
                  <td className="right num">{inr(b.balanceDue)}</td>
                  <td>{b.agentUserId ? name(b.agentUserId) : <span className="muted">—</span>}</td>
                  <td><StatusBadge status={b.status} />{b.status === 'HELD' && <div className="small"><HoldCountdown until={b.holdExpiresAt} /></div>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {data && <Pagination page={data} onPage={setPage} />}
    </section>
  );
}

/* --- Book a unit for a customer -------------------------------------------- */

export function NewBookingPage() {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const [customer, setCustomer] = useState<PickedCustomer | null>(() => params.get('customer')
    ? { userId: Number(params.get('customer')), name: params.get('name') || `Customer #${params.get('customer')}` } : null);
  const [listing, setListing] = useState<Listing | null>(null);
  const [unit, setUnit] = useState<Unit | null>(null);
  const [agentCode, setAgentCode] = useState('');
  const action = useAction();

  useEffect(() => {
    const id = params.get('listing');
    if (id) listingApi.get(id).then(setListing).catch(() => undefined);
  }, [params]);

  const step = !customer ? 0 : !unit ? 1 : 2;
  const token = unit && listing ? Math.max(1, Math.round((unit.price * listing.tokenPercent) / 100)) : 0;

  async function book(e: FormEvent) {
    e.preventDefault();
    if (!customer || !listing || !unit) return;
    const booking = await action.run(() => bookingApi.book(listing.id, unit.id, agentCode.trim() || undefined, customer.userId));
    if (booking) {
      toast(`${booking.bookingNo} reserved for ${customer.name}`);
      navigate(`/admin/bookings/${booking.id}?new=1`);
    }
  }

  return (
    <section>
      <PageHeader title="Book a unit for a customer" back={{ to: '/admin/bookings', label: 'Bookings' }}
        subtitle="For walk-in and phone customers. The unit is held for 15 minutes while you take the token." />
      <Steps steps={['Customer', 'Plot & unit', 'Confirm']} current={step} />
      <form onSubmit={book} className="split">
        <div>
          <Card title="1. Who is buying?">
            <CustomerPicker value={customer} onChange={setCustomer} label="Buyer" />
          </Card>
          <Card title="2. Which plot?">
            <ListingUnitPicker listing={listing} unit={unit} onChange={(l, u) => { setListing(l); setUnit(u); }} />
          </Card>
        </div>
        <div className="sticky">
          <Card title="3. Confirm">
            {unit && listing ? (
              <>
                <dl className="money-rows">
                  <dt>Plot</dt><dd>{listing.listingCode}</dd>
                  <dt>Unit</dt><dd>{unit.label} · {area(unit.areaSqM)}</dd>
                  <dt>Price</dt><dd>{inr(unit.price)}</dd>
                  <dt className="total">Token to collect now ({listing.tokenPercent}%)</dt><dd className="total">{inr(token)}</dd>
                </dl>
                <Field label="Agent code (optional)" placeholder="AG001001" value={agentCode} maxLength={20}
                  onChange={(e) => setAgentCode(e.target.value.toUpperCase())}
                  hint="Leave empty if you are the selling agent; you will earn the commission." />
                <Alert kind="warning">The unit is held for 15 minutes. Take the token now, or the hold lapses and the unit is freed.</Alert>
              </>
            ) : <p className="muted">Choose the buyer and an available unit first.</p>}
            <ErrorAlert error={action.error} />
            <button type="submit" className="primary wide" disabled={!customer || !unit || action.busy}>
              <Icon name="lock" size={16} /> Reserve unit
            </button>
          </Card>
        </div>
      </form>
    </section>
  );
}

/* --- Booking desk ----------------------------------------------------------- */

const FLOW: BookingStatus[] = ['HELD', 'BOOKED', 'PAID', 'REGISTERED'];
const FLOW_LABELS = ['Reserved', 'Token paid', 'Fully paid', 'Registered'];

export function BookingDeskPage() {
  const { id = '' } = useParams();
  const [params] = useSearchParams();
  const { hasPermission } = useAuth();
  const { data: b, error, loading, reload } = useApiData(() => bookingApi.get(id), [id]);
  const payments = useApiData(() => (hasPermission('PAYMENT_VIEW') ? bookingApi.payments(id) : Promise.resolve([])), [id]);
  const customer = useApiData(() => (b?.buyerUserId && hasPermission('CUSTOMER_VIEW')
    ? customerApi.get(b.buyerUserId).catch(() => null) : Promise.resolve(null)), [b?.buyerUserId]);
  const name = useNames([b?.buyerUserId, b?.agentUserId, ...(b?.events ?? []).map((e) => e.actorUserId)]);
  const [cancelling, setCancelling] = useState(false);

  if (loading && !b) return <Spinner />;
  if (!b) return <ErrorAlert error={error} />;
  const reloadAll = () => { void reload(); void payments.reload(); };
  const stepIndex = FLOW.indexOf(b.status);
  const closed = b.status === 'CANCELLED' || b.status === 'EXPIRED';
  const phone = customer.data?.profile.phone;

  return (
    <section>
      <PageHeader title={b.bookingNo} badge={<StatusBadge status={b.status} />} back={{ to: '/admin/bookings', label: 'Bookings' }}
        subtitle={<>{b.listingTitle} · {b.unitLabel} · {area(b.unitAreaSqM)}</>}
        actions={<>
          <button className="ghost no-print" onClick={() => window.print()}><Icon name="receipt" size={16} /> Print receipt</button>
          {!closed && b.status !== 'REGISTERED' && <Can permission="BOOKING_CANCEL">
            <button className="danger no-print" onClick={() => setCancelling(true)}>Cancel booking</button>
          </Can>}
        </>} />

      {params.get('new') === '1' && b.status === 'HELD' && <Alert kind="success">Unit reserved. Take the token below before the hold runs out.</Alert>}
      {closed ? (
        <div className="banner cancelled"><Icon name="xCircle" />
          <div><strong>{b.status === 'EXPIRED' ? 'The hold lapsed before the token was paid.' : 'This booking was cancelled.'}</strong>
            {b.cancelReason && <div className="small">Reason: {b.cancelReason}</div>}</div></div>
      ) : (
        <Steps steps={FLOW_LABELS} current={b.status === 'REGISTERED' ? FLOW.length : stepIndex + 1} />
      )}
      {b.status === 'HELD' && <HoldBanner until={b.holdExpiresAt} token={b.tokenAmount} />}
      {b.status === 'REGISTERED' && <div className="banner done"><Icon name="checkCircle" />
        <div><strong>Sale registered</strong> — registry {b.registryNumber} on {date(b.registryDate)}.</div></div>}

      <div className="split">
        <div>
          <Card title="Money">
            <dl className="money-rows">
              <dt>Unit price</dt><dd>{inr(b.unitPrice)}</dd>
              <dt>Booking token</dt><dd>{inr(b.tokenAmount)}</dd>
              <dt>Received</dt><dd>{inr(b.amountPaid)}</dd>
              <dt className="total">Balance due</dt><dd className="total">{inr(b.balanceDue)}</dd>
            </dl>
            <div className="progress"><span style={{ width: `${Math.min(100, (Number(b.amountPaid) / Number(b.unitPrice)) * 100)}%` }} /></div>
            <p className="muted small" style={{ marginTop: '0.4rem' }}>
              {Math.round((Number(b.amountPaid) / Number(b.unitPrice)) * 100)}% paid
            </p>
          </Card>

          {(b.status === 'HELD' || b.status === 'BOOKED') && (
            <Can permission="PAYMENT_CREATE"><CounterPaymentForm booking={b} onRecorded={reloadAll} /></Can>
          )}
          {b.status === 'PAID' && <Can permission="BOOKING_UPDATE"><RegistryForm booking={b} onDone={reloadAll} /></Can>}

          <Can permission="PAYMENT_VIEW">
            <Card title="Payments" flush>
              <ErrorAlert error={payments.error} />
              {payments.data?.length === 0 && <p className="muted" style={{ padding: '0 1.1rem 1rem' }}>No payments yet.</p>}
              {(payments.data?.length ?? 0) > 0 && (
                <div className="table-wrap" style={{ border: 'none', borderRadius: 0 }}>
                  <table>
                    <thead><tr><th>Payment</th><th>Channel</th><th>Reference</th><th className="right">Amount</th><th>Status</th><th>Date</th></tr></thead>
                    <tbody>{payments.data?.map((p) => (
                      <tr key={p.id}>
                        <td>{p.paymentNo}</td><td>{channelOf(p)}</td>
                        <td className="small">{p.provider === 'counter' ? counterReference(p.reference) : p.providerOrderId}</td>
                        <td className="right num">{inr(p.amount)}</td><td><StatusBadge status={p.status} /></td>
                        <td>{dateTime(p.capturedAt ?? p.createdAt)}</td>
                      </tr>
                    ))}</tbody>
                  </table>
                </div>
              )}
            </Card>
          </Can>
        </div>

        <div>
          <Card title="Customer">
            <p className="strong" style={{ marginBottom: '0.2rem' }}>{name(b.buyerUserId)}</p>
            {phone && <p><a href={`tel:${phone}`}><Icon name="phone" size={14} /> {phone}</a></p>}
            {b.buyerUserId && hasPermission('CUSTOMER_VIEW') && <Link to={`/admin/customers/${b.buyerUserId}`} className="small">Open customer</Link>}
            <hr />
            <p className="muted small" style={{ marginBottom: '0.2rem' }}>Agent</p>
            <p>{b.agentUserId ? name(b.agentUserId) : 'No agent'}</p>
          </Card>
          <Card title="Plot">
            <p><Link to={`/plots/${b.listingId}`} target="_blank">{b.listingTitle}</Link><span className="muted small"> · {b.listingCode}</span></p>
            {b.location ? (
              <>
                <p className="small">{b.location.plotCode} · {place(b.location.village, b.location.district, b.location.state)}</p>
                {b.location.latitude != null && (
                  <a className="button sm" target="_blank" rel="noreferrer"
                    href={`https://maps.google.com/?q=${b.location.latitude},${b.location.longitude}`}><Icon name="map" size={14} /> Open in Google Maps</a>
                )}
              </>
            ) : <p className="muted small">Exact location is shared once the token is paid.</p>}
          </Card>
          <Card title="History">
            <ol className="timeline">
              {(b.events ?? []).map((e, i) => (
                <li key={i}>
                  <div className="what">{humanize(e.type)}{e.amount ? ` · ${inr(e.amount)}` : ''}</div>
                  <div className="when">{dateTime(e.at)}{e.actorUserId ? ` · ${name(e.actorUserId)}` : ''}</div>
                  {e.note && <div className="small muted">{e.note}</div>}
                </li>
              ))}
            </ol>
          </Card>
        </div>
      </div>

      {cancelling && <CancelModal booking={b} onClose={() => setCancelling(false)} onDone={() => { setCancelling(false); reloadAll(); }} />}
    </section>
  );
}

function HoldBanner({ until, token }: { until?: string; token: number }) {
  const left = useSecondsLeft(until);
  if (left == null) return null;
  return (
    <div className={`countdown ${left <= 0 ? 'over' : ''}`} role="timer">
      <Icon name="clock" size={28} />
      <span className="clock">{mmss(left)}</span>
      <div>{left > 0
        ? <><strong>Unit on hold.</strong> Collect the token of {inr(token)} before {dateTime(until)}.</>
        : <><strong>The hold has lapsed.</strong> The unit is released within a minute; book again if the customer still wants it.</>}</div>
    </div>
  );
}

export function CounterPaymentForm({ booking: b, onRecorded }: { booking: Booking; onRecorded: () => void }) {
  const due = b.status === 'HELD' ? b.tokenAmount : b.balanceDue;
  const [amount, setAmount] = useState(String(due));
  const [method, setMethod] = useState<CounterMethod>('CASH');
  const [reference, setReference] = useState('');
  const [key, setKey] = useState(() => actionKey('ctr'));
  const action = useAction();
  useEffect(() => { setAmount(String(b.status === 'HELD' ? b.tokenAmount : b.balanceDue)); }, [b.status, b.tokenAmount, b.balanceDue]);

  async function submit(e: FormEvent) {
    e.preventDefault();
    const paid = await action.run(() => bookingApi.payAtCounter(b.id, { amount: Number(amount), method, reference: reference.trim() }, key));
    if (paid) {
      toast(`${inr(paid.amount)} recorded (${paid.paymentNo})`);
      setReference('');
      setKey(actionKey('ctr'));
      onRecorded();
    }
  }

  return (
    <Card title="Record payment at counter" className="no-print">
      <form onSubmit={submit}>
        <div className="grid-3">
          <Field label="Amount (₹)" type="number" min={1} max={b.balanceDue} step="1" required value={amount}
            onChange={(e) => setAmount(e.target.value)}
            hint={b.status === 'HELD' ? `At least the token, ${inr(b.tokenAmount)}` : `Balance ${inr(b.balanceDue)}`} />
          <SelectField label="Method" value={method} onChange={(e) => setMethod(e.target.value as CounterMethod)}>
            {COUNTER_METHODS.map((m) => <option key={m} value={m}>{METHOD_LABEL[m]}</option>)}
          </SelectField>
          <Field label="Reference" required maxLength={60} value={reference} onChange={(e) => setReference(e.target.value)}
            placeholder={method === 'CASH' ? 'Receipt no.' : method === 'CHEQUE' ? 'Cheque no.' : 'UTR / txn id'} />
        </div>
        <ErrorAlert error={action.error} />
        <div className="actions">
          <button type="submit" className="primary" disabled={action.busy || !reference.trim() || !(Number(amount) > 0)}>
            <Icon name="counter" size={16} /> Record {inr(Number(amount) || 0)}
          </button>
          {b.status === 'HELD' && Number(amount) !== b.balanceDue && (
            <button type="button" className="ghost" onClick={() => setAmount(String(b.balanceDue))}>Full amount ({inr(b.balanceDue)})</button>
          )}
        </div>
      </form>
    </Card>
  );
}

function RegistryForm({ booking: b, onDone }: { booking: Booking; onDone: () => void }) {
  const [number, setNumber] = useState('');
  const [on, setOn] = useState(today());
  const action = useAction();
  return (
    <Card title="Record the registry" className="no-print">
      <p className="muted small">The sale deed is registered at the sub-registrar office. Recording it sells the unit, settles the money
        and starts agent commissions.</p>
      <form onSubmit={async (e) => {
        e.preventDefault();
        if (await action.run(() => bookingApi.register(b.id, number.trim(), on))) {
          toast('Registry recorded — sale complete');
          onDone();
        }
      }}>
        <div className="grid-2">
          <Field label="Registry number" required maxLength={50} placeholder="JAI/2026/7781" value={number} onChange={(e) => setNumber(e.target.value)} />
          <Field label="Registry date" type="date" required max={today()} value={on} onChange={(e) => setOn(e.target.value)} />
        </div>
        <ErrorAlert error={action.error} />
        <button type="submit" className="primary" disabled={!number.trim() || action.busy}><Icon name="doc" size={16} /> Record registry</button>
      </form>
    </Card>
  );
}

function CancelModal({ booking: b, onClose, onDone }: { booking: Booking; onClose: () => void; onDone: () => void }) {
  const [reason, setReason] = useState('');
  const action = useAction();
  return (
    <Modal title={`Cancel ${b.bookingNo}?`} onClose={onClose}
      footer={<>
        <button onClick={onClose}>Keep booking</button>
        <button className="danger" disabled={!reason.trim() || action.busy} onClick={async () => {
          if (await action.run(() => bookingApi.cancel(b.id, reason.trim()))) {
            toast('Booking cancelled');
            onDone();
          }
        }}>Cancel booking</button>
      </>}>
      <p>The unit goes back on sale.</p>
      {Number(b.amountPaid) > 0 && (
        <Alert kind="warning">{inr(b.amountPaid)} has been paid. It becomes a refund request that finance must approve.</Alert>
      )}
      <TextArea label="Reason" required maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)}
        placeholder="Customer changed their mind / loan not sanctioned / …" />
      <ErrorAlert error={action.error} />
    </Modal>
  );
}
