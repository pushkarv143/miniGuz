import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import {
  AREA_UNITS, bookingApi, careApi, DOCUMENT_TYPES, ID_KINDS, listingApi, plotApi, PLOT_KINDS, portfolioApi, REQUIRED_DOCUMENTS,
  rewardApi, type AreaUnit, type Booking, type BookingStatus, type DocumentType, type PlotKind,
} from '../../api/business';
import { Icon } from '../../components/Icon';
import { ListingCard } from '../../components/ListingCard';
import { LocationFields } from '../../components/LocationFields';
import {
  Alert, Card, EmptyState, EnumOptions, ErrorAlert, Fact, Field, PageHeader, SelectField, Spinner, StatusBadge, Steps,
  TextArea, toast,
} from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';
import { AREA_UNIT_LABEL, area, areaWithUnit, date, dateTime, humanize, inr, inrShort, place, relative } from '../../lib/format';

/* ---------------------------------------------------------------------------
   Shortlist and enquiries
   --------------------------------------------------------------------------- */

export function FavoritesPage() {
  const { data, error, loading } = useApiData(listingApi.favorites, []);
  return (
    <section>
      <PageHeader title="Saved plots" subtitle="Your shortlist. Units free up when other buyers' reservations lapse." />
      {loading && <Spinner />}<ErrorAlert error={error} />
      {data?.length === 0 && (
        <EmptyState icon="heart" title="Nothing saved yet" action={<Link className="button primary" to="/plots">Browse plots</Link>}>
          Tap “Save to shortlist” on any plot to compare it later.
        </EmptyState>
      )}
      <div className="listing-grid">{data?.map((l) => <ListingCard key={l.id} listing={l} />)}</div>
    </section>
  );
}

export function EnquiriesPage() {
  const { data, error, loading } = useApiData(listingApi.myInquiries, []);
  return (
    <section>
      <PageHeader title="My enquiries" subtitle="Questions you asked sellers. The agent calls you on your registered mobile." />
      {loading && <Spinner />}<ErrorAlert error={error} />
      {data?.content.length === 0 && (
        <EmptyState icon="phone" title="No enquiries yet" action={<Link className="button primary" to="/plots">Find a plot</Link>}>
          Ask about road access, site visits or documents from any listing.
        </EmptyState>
      )}
      <div className="stack">
        {data?.content.map((i) => (
          <div key={i.id} className="card" style={{ marginBottom: 0 }}>
            <div className="card-header">
              <Link to={`/plots/${i.listingId}`}><strong>{i.listingTitle}</strong></Link>
              <StatusBadge status={i.status} label={i.status === 'NEW' ? 'Waiting for agent' : humanize(i.status)} />
            </div>
            <p style={{ margin: 0 }}>{i.message}</p>
            <span className="muted small">{i.listingCode} · sent {relative(i.createdAt)}</span>
          </div>
        ))}
      </div>
    </section>
  );
}

/* ---------------------------------------------------------------------------
   Bookings and payments
   --------------------------------------------------------------------------- */

const BOOKING_STEPS = ['Reserved', 'Token paid', 'Fully paid', 'Registered'];
const STEP_OF: Record<BookingStatus, number> = { HELD: 0, BOOKED: 1, PAID: 2, REGISTERED: 4, CANCELLED: -1, EXPIRED: -1 };

function paidPercent(b: Booking) {
  return b.unitPrice ? Math.min(100, Math.round((b.amountPaid / b.unitPrice) * 100)) : 0;
}

export function BookingsPage() {
  const { data, error, loading } = useApiData(() => bookingApi.list(), []);
  return (
    <section>
      <PageHeader title="My bookings" subtitle="Reservations, payments and registry status." />
      {loading && <Spinner />}<ErrorAlert error={error} />
      {data?.content.length === 0 && (
        <EmptyState icon="receipt" title="No bookings yet" action={<Link className="button primary" to="/plots">Find a plot</Link>}>
          Reserve a unit with a token; you then pay the balance at your pace.
        </EmptyState>
      )}
      <div className="stack">
        {data?.content.map((b) => (
          <Link key={b.id} to={`/bookings/${b.id}`} className="card" style={{ color: 'inherit', marginBottom: 0, textDecoration: 'none' }}>
            <div className="card-header">
              <div><strong>{b.listingTitle} · {b.unitLabel}</strong><div className="muted small">{b.bookingNo} · {area(b.unitAreaSqM)} · booked {date(b.createdAt)}</div></div>
              <StatusBadge status={b.status} />
            </div>
            <div className="row" style={{ alignItems: 'center' }}>
              <div style={{ flex: 1, minWidth: 200 }}>
                <div className="progress"><span style={{ width: `${paidPercent(b)}%` }} /></div>
                <span className="muted small">{inr(b.amountPaid)} paid of {inr(b.unitPrice)}</span>
              </div>
              {b.status === 'HELD' && <span className="badge tone-amber plain">Pay token {inr(b.tokenAmount)}</span>}
              {b.status === 'BOOKED' && <span className="muted small">Balance {inr(b.balanceDue)}</span>}
              {b.registryNumber && <span className="muted small">Registry {b.registryNumber}</span>}
            </div>
          </Link>
        ))}
      </div>
    </section>
  );
}

function useCountdown(until?: string) {
  const [now, setNow] = useState(Date.now());
  useEffect(() => {
    if (!until) return undefined;
    const t = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(t);
  }, [until]);
  if (!until) return null;
  const left = Math.max(0, Math.floor((new Date(until).getTime() - now) / 1000));
  return { left, text: `${Math.floor(left / 60)}:${String(left % 60).padStart(2, '0')}` };
}

export function BookingDetailPage() {
  const { id = '' } = useParams();
  const { data: b, error, loading, reload } = useApiData(() => bookingApi.get(id), [id]);
  const payments = useApiData(() => bookingApi.payments(id), [id]);
  const [amount, setAmount] = useState('');
  const [reason, setReason] = useState('');
  const [cancelling, setCancelling] = useState(false);
  const action = useAction();
  const countdown = useCountdown(b?.status === 'HELD' ? b.holdExpiresAt : undefined);

  if (loading) return <Spinner />;
  if (!b) return <ErrorAlert error={error} />;
  const due = b.status === 'HELD' ? b.tokenAmount : b.balanceDue;
  const canPay = b.status === 'HELD' || b.status === 'BOOKED';
  const step = STEP_OF[b.status];

  async function pay(event: FormEvent) {
    event.preventDefault();
    const payment = await action.run(() => bookingApi.pay(id, Number(amount || due)));
    if (!payment) return;
    // Development: the built-in fake provider is completed here. With a real provider the
    // checkout opens with payment.providerOrderId and the webhook confirms the payment.
    if (payment.provider === 'fake') await action.run(() => bookingApi.simulate(payment.id), 'Payment received.');
    setAmount('');
    void reload();
    void payments.reload();
  }

  async function cancel(event: FormEvent) {
    event.preventDefault();
    if (await action.run(() => bookingApi.cancel(id, reason.trim()), 'Booking cancelled.')) {
      setCancelling(false);
      void reload();
    }
  }

  return (
    <section>
      <PageHeader back={{ to: '/bookings', label: 'My bookings' }} title={`${b.listingTitle} · ${b.unitLabel}`}
        badge={<StatusBadge status={b.status} />} subtitle={`${b.bookingNo} · ${b.listingCode}`} />

      {step >= 0 ? <Steps steps={BOOKING_STEPS} current={step} /> : (
        <Alert kind="warning">This booking is {b.status.toLowerCase()}{b.cancelReason ? `: ${b.cancelReason}` : ''}.
          {b.amountPaid > 0 && ' Money you paid is refunded after our finance team approves it (5–7 working days).'}</Alert>
      )}

      {b.status === 'HELD' && countdown && (
        <Alert kind={countdown.left > 120 ? 'warning' : 'error'}>
          <strong>Reserved for you for {countdown.text} more.</strong> Pay the token of {inr(b.tokenAmount)} to confirm, or the unit is released.
        </Alert>
      )}

      <div className="split">
        <div>
          <Card title="Amounts">
            <div className="fact-grid">
              <Fact label="Price">{inr(b.unitPrice)}</Fact>
              <Fact label="Token">{inr(b.tokenAmount)}</Fact>
              <Fact label="Paid">{inr(b.amountPaid)}</Fact>
              <Fact label="Balance">{inr(b.balanceDue)}</Fact>
              <Fact label="Area">{area(b.unitAreaSqM)}</Fact>
              {b.registryNumber && <Fact label="Registry">{b.registryNumber} · {date(b.registryDate)}</Fact>}
            </div>
            <div className="progress" style={{ marginTop: '1rem' }}><span style={{ width: `${paidPercent(b)}%` }} /></div>
          </Card>

          {b.location && (
            <Card title="Exact location">
              <p style={{ margin: 0 }}>{b.location.plotCode} · {place(b.location.village, b.location.district, b.location.state)}
                {b.location.latitude != null && <> · <a href={`https://maps.google.com/?q=${b.location.latitude},${b.location.longitude}`} target="_blank" rel="noreferrer">Open in Google Maps <Icon name="external" size={13} /></a></>}</p>
            </Card>
          )}

          <Card title="Payments">
            {payments.data?.length === 0 && <p className="muted">No payments yet.</p>}
            {payments.data && payments.data.length > 0 && (
              <div className="table-wrap">
                <table>
                  <thead><tr><th>Receipt</th><th className="right">Amount</th><th>Method</th><th>Status</th><th>Date</th></tr></thead>
                  <tbody>{payments.data.map((p) => (
                    <tr key={p.id}><td>{p.paymentNo}</td><td className="right num">{inr(p.amount)}</td>
                      <td>{p.provider === 'counter' ? 'At office' : 'Online'}</td>
                      <td><StatusBadge status={p.status} /></td><td>{dateTime(p.capturedAt ?? p.createdAt)}</td></tr>
                  ))}</tbody>
                </table>
              </div>
            )}
          </Card>

          <Card title="History">
            <ul className="timeline">
              {b.events?.map((e, i) => (
                <li key={i}><div className="what">{humanize(e.type)}{e.amount ? ` · ${inr(e.amount)}` : ''}</div>
                  <div className="when">{dateTime(e.at)}{e.note ? ` — ${e.note}` : ''}</div></li>
              ))}
            </ul>
          </Card>
        </div>

        <aside className="stack">
          {canPay && (
            <form className="price-card" onSubmit={pay}>
              <h3>{b.status === 'HELD' ? 'Pay the token' : 'Pay the balance'}</h3>
              <Field label="Amount (₹)" type="number" min={1} max={b.balanceDue} placeholder={String(due)} value={amount}
                onChange={(e) => setAmount(e.target.value)}
                hint={b.status === 'HELD' ? `At least ${inr(b.tokenAmount)}. You may pay more.` : `Up to ${inr(b.balanceDue)}; pay in parts if you like.`} />
              <button className="primary lg wide" type="submit" disabled={action.busy}>Pay {inr(Number(amount || due))}</button>
              <p className="muted small" style={{ margin: 0 }}>Or pay at any MiniGaj office by cash, cheque, UPI or NEFT — quote {b.bookingNo}.</p>
            </form>
          )}
          {action.message && <Alert kind="success">{action.message}</Alert>}
          <ErrorAlert error={action.error} />
          {canPay && !cancelling && (
            <button className="danger" onClick={() => setCancelling(true)}>Cancel booking</button>
          )}
          {cancelling && (
            <form className="card" onSubmit={cancel}>
              <h3>Cancel this booking?</h3>
              <p className="muted small">The unit is released. {b.amountPaid > 0 ? `${inr(b.amountPaid)} you paid is refunded after our finance team approves it.` : ''}</p>
              <TextArea label="Reason" required maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
              <div className="actions">
                <button type="submit" className="danger" disabled={action.busy || !reason.trim()}>Cancel booking</button>
                <button type="button" className="ghost" onClick={() => setCancelling(false)}>Keep it</button>
              </div>
            </form>
          )}
          {b.status === 'PAID' && <Alert kind="info">Fully paid. Our team will contact you to fix the registry date.</Alert>}
          {b.status === 'REGISTERED' && <Alert kind="success">Congratulations! The land is registered in your name. <Link to="/portfolio">See your portfolio</Link></Alert>}
        </aside>
      </div>
    </section>
  );
}

/* ---------------------------------------------------------------------------
   Selling: my plots
   --------------------------------------------------------------------------- */

const EMPTY_PLOT = {
  title: '', description: '', plotType: 'RESIDENTIAL' as PlotKind, area: '', areaUnit: 'GAJ' as AreaUnit, village: '', tehsil: '',
  district: '', state: '', postalCode: '', khasraNumber: '', surveyNumber: '', plotNumber: '', askingPrice: '', roadWidthFt: '',
};

export function MyPlotsPage() {
  const { data, error, loading } = useApiData(() => plotApi.mine(), []);
  const [form, setForm] = useState(EMPTY_PLOT);
  const [open, setOpen] = useState(false);
  const action = useAction();
  const navigate = useNavigate();
  const set = (key: keyof typeof form) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>) =>
    setForm({ ...form, [key]: e.target.value });
  const opt = (v: string) => v.trim() || undefined;

  async function create(event: FormEvent) {
    event.preventDefault();
    const plot = await action.run(() => plotApi.create({
      title: opt(form.title), description: opt(form.description), plotType: form.plotType, area: Number(form.area),
      areaUnit: form.areaUnit, village: opt(form.village), tehsil: opt(form.tehsil), district: opt(form.district),
      state: form.state.trim(), postalCode: opt(form.postalCode), khasraNumber: opt(form.khasraNumber),
      surveyNumber: opt(form.surveyNumber), plotNumber: opt(form.plotNumber),
      askingPrice: form.askingPrice ? Number(form.askingPrice) : undefined, roadWidthFt: form.roadWidthFt ? Number(form.roadWidthFt) : undefined,
    }));
    if (plot) navigate(`/my-plots/${plot.summary.id}`);
  }

  const showForm = open || data?.content.length === 0;
  return (
    <section>
      <PageHeader title="Sell my land" subtitle="Register a plot, upload the papers and our team verifies it for listing."
        actions={!showForm && <button className="primary" onClick={() => setOpen(true)}><Icon name="plus" size={16} /> Register a plot</button>} />
      {loading && <Spinner />}<ErrorAlert error={error} />
      {data && data.content.length > 0 && (
        <div className="table-wrap" style={{ marginBottom: '1.25rem' }}>
          <table>
            <thead><tr><th>Plot</th><th>Location</th><th>Area</th><th className="right">Asking</th><th>Status</th></tr></thead>
            <tbody>{data.content.map((p) => (
              <tr key={p.id} className="clickable" onClick={() => navigate(`/my-plots/${p.id}`)}>
                <td><Link to={`/my-plots/${p.id}`}><strong>{p.title || p.plotCode}</strong></Link><span className="sub">{p.plotCode}</span></td>
                <td>{place(p.village, p.district)}</td><td>{areaWithUnit(p.area, p.areaUnit)}</td>
                <td className="right num">{inrShort(p.askingPrice)}</td>
                <td><StatusBadge status={p.status} /></td></tr>
            ))}</tbody>
          </table>
        </div>
      )}
      {showForm && (
        <form className="card" onSubmit={create}>
          <h2>Register a plot to sell</h2>
          <div className="grid-2">
            <Field label="Title" placeholder="200 gaj corner plot near Sanganer" value={form.title} onChange={set('title')} />
            <SelectField label="Land use" value={form.plotType} onChange={set('plotType')}><EnumOptions values={PLOT_KINDS} /></SelectField>
          </div>
          <div className="grid-3">
            <Field label="Area" type="number" required min={0.01} step="0.01" value={form.area} onChange={set('area')} />
            <SelectField label="Unit" value={form.areaUnit} onChange={set('areaUnit')}><EnumOptions values={AREA_UNITS} labels={AREA_UNIT_LABEL} /></SelectField>
            <Field label="Road width (ft)" type="number" min={1} value={form.roadWidthFt} onChange={set('roadWidthFt')} />
          </div>
          <h3>Where is the plot?</h3>
          <LocationFields value={form} showCity={false} villageLabel="Village / colony"
            onChange={(patch) => setForm({ ...form, ...patch } as typeof form)} />
          <div className="grid-3">
            <Field label="Asking price (₹)" type="number" min={0} value={form.askingPrice} onChange={set('askingPrice')} />
          </div>
          <div className="grid-3">
            <Field label="Khasra number" value={form.khasraNumber} onChange={set('khasraNumber')} />
            <Field label="Survey number" value={form.surveyNumber} onChange={set('surveyNumber')} />
            <Field label="Plot number" value={form.plotNumber} onChange={set('plotNumber')} />
          </div>
          <p className="muted small">Give at least one of khasra, survey or plot number — it is needed before verification.</p>
          <TextArea label="Description" value={form.description} onChange={set('description')}
            placeholder="Road access, nearby landmarks, water and electricity…" />
          <ErrorAlert error={action.error} />
          <div className="actions">
            <button className="primary" type="submit" disabled={action.busy}>Register and add documents</button>
            {data && data.content.length > 0 && <button type="button" className="ghost" onClick={() => setOpen(false)}>Cancel</button>}
          </div>
        </form>
      )}
    </section>
  );
}

const PLOT_STEPS = ['Registered', 'Documents', 'Verification', 'Listed', 'Sold'];
const PLOT_STEP: Record<string, number> = { DRAFT: 1, REJECTED: 1, KYC_SUBMITTED: 2, VERIFIED: 3, LISTED: 4, SOLD: 5, WITHDRAWN: 0 };

export function MyPlotDetailPage() {
  const { id = '' } = useParams();
  const { data: p, error, loading, reload } = useApiData(() => plotApi.get(id), [id]);
  const [doc, setDoc] = useState<{ type: DocumentType; file?: File; idKind: string; idNumber: string }>(
    { type: 'SALE_DEED', idKind: 'AADHAAR', idNumber: '' });
  const action = useAction();

  if (loading) return <Spinner />;
  if (!p) return <ErrorAlert error={error} />;
  const s = p.summary;
  const editable = s.status === 'DRAFT' || s.status === 'REJECTED';
  const hasDoc = (t: DocumentType) => p.documents.some((d) => d.type === t && d.status !== 'REJECTED');

  async function upload(event: FormEvent) {
    event.preventDefault();
    if (!doc.file) return;
    const file = doc.file;
    const identity = doc.type === 'IDENTITY_PROOF';
    if (await action.run(() => plotApi.upload(id, doc.type, file, identity ? doc.idKind : undefined,
      identity ? doc.idNumber.trim() : undefined), 'Document uploaded.')) {
      setDoc({ ...doc, file: undefined, idNumber: '' });
      (event.target as HTMLFormElement).reset();
      void reload();
    }
  }

  return (
    <section>
      <PageHeader back={{ to: '/my-plots', label: 'My plots' }} title={s.title || s.plotCode} badge={<StatusBadge status={s.status} />}
        subtitle={`${s.plotCode} · ${areaWithUnit(s.area, s.areaUnit)} · ${place(s.village, s.district, s.state)}`} />
      {s.status !== 'WITHDRAWN' && <Steps steps={PLOT_STEPS} current={PLOT_STEP[s.status] ?? 0} />}
      {p.rejectionReason && <Alert kind="warning"><strong>Our team needs changes:</strong> {p.rejectionReason}. Fix the documents and submit again.</Alert>}
      {s.status === 'KYC_SUBMITTED' && <Alert kind="info">Submitted {relative(p.kycSubmittedAt)}. Our verification desk is checking the papers; a site visit follows.</Alert>}
      {s.status === 'VERIFIED' && <Alert kind="success">Verified! Our team will publish the listing shortly.</Alert>}
      {s.status === 'LISTED' && <Alert kind="success">Your plot is live for buyers. You will be notified of bookings.</Alert>}

      <div className="split">
        <div>
          <Card title="Documents">
            <div className="stack" style={{ gap: '0.4rem', marginBottom: '1rem' }}>
              {REQUIRED_DOCUMENTS.map((t) => (
                <div key={t} className={`check-row ${hasDoc(t) ? 'pass' : ''}`}>
                  <Icon name={hasDoc(t) ? 'checkCircle' : 'file'} size={18} />
                  <span className="label">{humanize(t)} <span className="req">*</span></span>
                  {hasDoc(t) ? <span className="muted small">Uploaded</span> : <span className="muted small">Needed</span>}
                </div>
              ))}
            </div>
            {p.documents.length > 0 && (
              <div className="table-wrap">
                <table>
                  <thead><tr><th>Type</th><th>File</th><th>ID</th><th>Review</th></tr></thead>
                  <tbody>{p.documents.map((d) => (
                    <tr key={d.id}><td>{humanize(d.type)}</td><td>{d.fileName}</td><td>{d.idNumberMasked ?? '—'}</td>
                      <td><StatusBadge status={d.status} />{d.reviewNote && <span className="sub">{d.reviewNote}</span>}</td></tr>
                  ))}</tbody>
                </table>
              </div>
            )}
          </Card>

          {editable && (
            <form className="card" onSubmit={upload}>
              <h2>Upload a document</h2>
              <div className="grid-2">
                <SelectField label="Document" value={doc.type} onChange={(e) => setDoc({ ...doc, type: e.target.value as DocumentType })}>
                  <EnumOptions values={DOCUMENT_TYPES} />
                </SelectField>
                <label className="field"><span>File (PDF or photo, up to 10 MB)</span>
                  <input type="file" accept="application/pdf,image/jpeg,image/png,image/webp" onChange={(e) => setDoc({ ...doc, file: e.target.files?.[0] })} /></label>
              </div>
              {doc.type === 'IDENTITY_PROOF' && (
                <div className="grid-2">
                  <SelectField label="ID kind" value={doc.idKind} onChange={(e) => setDoc({ ...doc, idKind: e.target.value })}>
                    <EnumOptions values={ID_KINDS} />
                  </SelectField>
                  <Field label="ID number" required value={doc.idNumber} onChange={(e) => setDoc({ ...doc, idNumber: e.target.value })}
                    hint="Stored encrypted; only the last 4 characters are ever shown." />
                </div>
              )}
              <button type="submit" disabled={action.busy || !doc.file}><Icon name="upload" size={16} /> Upload</button>
            </form>
          )}

          <Card title="Photos">
            <p className="muted small">{p.media.length} photo{p.media.length === 1 ? '' : 's'} added. Clear daylight photos of the plot, road and boundary sell faster.</p>
            {s.status !== 'SOLD' && s.status !== 'WITHDRAWN' && (
              <label className="field"><span>Add a photo or short video</span>
                <input type="file" accept="image/*,video/mp4" onChange={async (e) => {
                  const file = e.target.files?.[0];
                  if (file && await action.run(() => plotApi.uploadMedia(id, file), 'Photo added.')) { e.target.value = ''; void reload(); }
                }} /></label>
            )}
          </Card>
        </div>

        <aside className="stack">
          {editable && (
            <div className="price-card">
              <h3>Ready for verification?</h3>
              {p.missingDocuments.length > 0
                ? <p className="muted small">Still needed: {p.missingDocuments.map(humanize).join(', ')}.</p>
                : <p className="muted small">All required documents are in. Our team checks them and visits the site.</p>}
              <button className="primary wide" disabled={action.busy || p.missingDocuments.length > 0}
                onClick={async () => { if (await action.run(() => plotApi.submit(id), 'Submitted for verification.')) void reload(); }}>
                Submit for verification
              </button>
            </div>
          )}
          {action.message && <Alert kind="success">{action.message}</Alert>}
          <ErrorAlert error={action.error} />
          <Card title="Details">
            <dl className="facts">
              <dt>Land use</dt><dd>{humanize(s.plotType)}</dd>
              <dt>Area</dt><dd>{areaWithUnit(s.area, s.areaUnit)} ({area(s.areaSqM, 'SQ_FT')})</dd>
              <dt>Khasra</dt><dd>{p.khasraNumber ?? '—'}</dd>
              <dt>Survey no.</dt><dd>{p.surveyNumber ?? '—'}</dd>
              <dt>Asking</dt><dd>{inr(s.askingPrice)}</dd>
            </dl>
          </Card>
          <Card title="History">
            <ul className="timeline">
              {p.history.map((h, i) => <li key={i}><div className="what">{humanize(h.to)}</div><div className="when">{dateTime(h.at)}{h.reason ? ` — ${h.reason}` : ''}</div></li>)}
            </ul>
          </Card>
        </aside>
      </div>
    </section>
  );
}

/* ---------------------------------------------------------------------------
   After the purchase: portfolio, care, rewards
   --------------------------------------------------------------------------- */

export function PortfolioPage() {
  const { data, error, loading, reload } = useApiData(portfolioApi.mine, []);
  const [asking, setAsking] = useState<Record<string, string>>({});
  const action = useAction();
  return (
    <section>
      <PageHeader title="My portfolio" subtitle="Registered land you own, valued at the latest market rate our team records." />
      {loading && <Spinner />}<ErrorAlert error={error ?? action.error} />
      {data && (
        <div className="stat-grid">
          <div className="stat"><span className="value">{data.holdings}</span><span className="label">Plots owned</span></div>
          <div className="stat"><span className="value">{inrShort(data.invested)}</span><span className="label">Invested</span></div>
          <div className="stat"><span className="value">{inrShort(data.currentValue)}</span><span className="label">Worth today</span></div>
          <div className="stat"><span className="value" style={{ color: data.gain >= 0 ? 'var(--success-text)' : 'var(--danger)' }}>
            {data.gain >= 0 ? '+' : ''}{data.gainPercent}%</span><span className="label">Gain ({inrShort(data.gain)})</span></div>
        </div>
      )}
      {data?.items.length === 0 && (
        <EmptyState icon="trend" title="Nothing here yet" action={<Link className="button primary" to="/plots">Find a plot</Link>}>
          Plots you buy appear here once the registry is done.
        </EmptyState>
      )}
      {data && data.items.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead><tr><th>Plot</th><th>Area</th><th className="right">Bought for</th><th className="right">Worth</th><th className="right">Gain</th><th>Resale</th></tr></thead>
            <tbody>{data.items.map((h) => (
              <tr key={h.bookingId}>
                <td><strong>{h.title} · {h.unitLabel}</strong><span className="sub">{h.plotCode} · {place(h.village, h.district)}{h.registryNumber ? ` · Registry ${h.registryNumber}` : ''}</span></td>
                <td>{area(h.areaSqM)}</td><td className="right num">{inr(h.purchasePrice)}</td>
                <td className="right num">{inr(h.currentValue)}{h.valuedOn && <span className="sub">as of {date(h.valuedOn)}</span>}</td>
                <td className="right num">{h.gainPercent}%</td>
                <td>{h.resaleStatus && h.resaleStatus !== 'CLOSED' ? <StatusBadge status={h.resaleStatus} /> : (
                  <form className="input-group" onSubmit={async (e) => {
                    e.preventDefault();
                    const price = Number(asking[h.bookingId] || Math.round(h.currentValue));
                    if (await action.run(() => portfolioApi.resale(h.bookingId, price))) { toast('Resale request sent. Our team will call you.'); void reload(); }
                  }}>
                    <input type="number" min={1} aria-label={`Asking price for ${h.title}`} placeholder={String(Math.round(h.currentValue))}
                      style={{ width: 130 }} value={asking[h.bookingId] ?? ''} onChange={(e) => setAsking({ ...asking, [h.bookingId]: e.target.value })} />
                    <button className="sm" type="submit" disabled={action.busy}>Resell</button>
                  </form>
                )}</td>
              </tr>
            ))}</tbody>
          </table>
        </div>
      )}
    </section>
  );
}

const CARE_PLANS = [
  { plan: 'BASIC', name: 'Basic', price: 3000, visits: 'Every 3 months' },
  { plan: 'STANDARD', name: 'Standard', price: 6000, visits: 'Every month' },
  { plan: 'PREMIUM', name: 'Premium', price: 12000, visits: 'Every 15 days' },
];

export function CarePage() {
  const contracts = useApiData(() => careApi.list(), []);
  const plots = useApiData(() => plotApi.mine(), []);
  const [form, setForm] = useState({ plotId: '', plan: 'STANDARD' });
  const action = useAction();
  const options = plots.data?.content.filter((p) => ['VERIFIED', 'LISTED', 'SOLD'].includes(p.status)) ?? [];
  return (
    <section>
      <PageHeader title="Property care" subtitle="We visit your land regularly, check the boundary and report encroachment with photos." />
      <ErrorAlert error={contracts.error ?? action.error} />
      {contracts.loading && <Spinner />}
      {contracts.data?.content.map((c) => (
        <div className="card" key={c.id}>
          <div className="card-header">
            <div><strong>{c.plotTitle ?? c.plotCode}</strong><div className="muted small">{c.plotCode} · {place(c.village, c.district)}</div></div>
            <StatusBadge status={c.status} />
          </div>
          <div className="fact-grid">
            <Fact label="Plan">{humanize(c.plan)}</Fact>
            <Fact label="Yearly">{inr(c.annualPrice)}</Fact>
            <Fact label="Valid till">{date(c.endDate)}</Fact>
            <Fact label="Next visit">{c.nextInspectionDue ? date(c.nextInspectionDue) : 'After activation'}{c.inspectionOverdue ? ' (overdue)' : ''}</Fact>
          </div>
        </div>
      ))}
      {contracts.data?.content.length === 0 && options.length === 0 && (
        <EmptyState icon="leaf" title="No care plans yet" action={<Link className="button" to="/property-care">See the plans</Link>}>
          Care can be requested for verified land you own. For land you bought, our team can set it up for you.
        </EmptyState>
      )}
      {options.length > 0 && (
        <form className="card" onSubmit={async (e) => {
          e.preventDefault();
          if (await action.run(() => careApi.request(form.plotId, form.plan))) { toast('Requested. We will confirm the start date.'); void contracts.reload(); }
        }}>
          <h2>Request care for a plot</h2>
          <SelectField label="Plot" required value={form.plotId} onChange={(e) => setForm({ ...form, plotId: e.target.value })}>
            <option value="">Choose…</option>
            {options.map((p) => <option key={p.id} value={p.id}>{p.plotCode} {p.title ?? ''}</option>)}
          </SelectField>
          <div className="feature-grid" style={{ gridTemplateColumns: 'repeat(auto-fill, minmax(180px, 1fr))', marginBottom: '1rem' }} role="radiogroup" aria-label="Plan">
            {CARE_PLANS.map((p) => (
              <label key={p.plan} className="feature" style={{ cursor: 'pointer', borderColor: form.plan === p.plan ? 'var(--primary)' : undefined, borderWidth: form.plan === p.plan ? 2 : 1 }}>
                <input type="radio" name="plan" className="sr-only" checked={form.plan === p.plan} onChange={() => setForm({ ...form, plan: p.plan })} />
                <h3>{p.name}</h3><strong>{inr(p.price)}/yr</strong><p>{p.visits}</p>
              </label>
            ))}
          </div>
          <button className="primary" type="submit" disabled={action.busy || !form.plotId}>Request care</button>
        </form>
      )}
    </section>
  );
}

export function RewardsPage() {
  const rewards = useApiData(rewardApi.mine, []);
  const referral = useApiData(rewardApi.referral, []);
  return (
    <section>
      <PageHeader title="Rewards" subtitle="Credits you earn by referring friends and from our campaigns." />
      {referral.data && (
        <div className="cta-band" style={{ marginBottom: '1rem' }}>
          <div>
            <h2>Invite friends, earn ₹1,000</h2>
            <p>When a friend you refer makes their first payment, you get ₹1,000 credit. {referral.data.usedCount} friend(s) joined so far.</p>
          </div>
          <div className="actions tight">
            <span className="code" style={{ background: 'rgba(255,255,255,0.12)', padding: '0.5rem 0.9rem', borderRadius: 8 }}>{referral.data.code}</span>
            <button className="accent" onClick={async () => {
              try { await navigator.clipboard.writeText(referral.data!.code); toast('Referral code copied'); } catch { toast(referral.data!.code); }
            }}><Icon name="clipboard" size={16} /> Copy code</button>
          </div>
        </div>
      )}
      {referral.data && referral.data.referrals.length > 0 && (
        <Card title="Friends who joined">
          <ul className="plain-list">{referral.data.referrals.map((r, i) => (
            <li key={i}>{r.firstName} <StatusBadge status={r.status} />{r.joinedAt && <span className="muted small"> · joined {date(r.joinedAt)}</span>}</li>
          ))}</ul>
        </Card>
      )}
      {rewards.data && (
        <Card title={`Credits: ${inr(rewards.data.availableBalance)}`}>
          {rewards.data.rewards.length === 0 && <p className="muted">No credits yet.</p>}
          <ul className="plain-list">{rewards.data.rewards.map((r) => (
            <li key={r.id}><strong>{inr(r.amount)}</strong> · {humanize(r.type)} <StatusBadge status={r.status} />
              <span className="muted small"> · valid until {date(r.expiresOn)}</span></li>
          ))}</ul>
          <p className="muted small" style={{ margin: 0 }}>Credits are adjusted against your next booking at our office.</p>
        </Card>
      )}
      <ErrorAlert error={rewards.error ?? referral.error} />
    </section>
  );
}

