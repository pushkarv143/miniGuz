import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { ApiError, downloadFile } from '../../api/client';
import {
  AREA_UNITS, DOCUMENT_TYPES, ID_KINDS, PLOT_KINDS, REQUIRED_DOCUMENTS, listingApi, plotApi, portfolioApi,
  type AreaUnit, type CheckDefinition, type CheckResult, type DocumentType, type PlotDetail, type PlotDocument,
  type PlotInput, type PlotKind, type PlotMedia, type PlotStatus,
} from '../../api/business';
import { useAuth } from '../../auth/AuthContext';
import { Can } from '../../auth/Can';
import { Icon } from '../../components/Icon';
import { LocationFields } from '../../components/LocationFields';
import { CustomerPicker, type PickedCustomer } from '../../components/office/Pickers';
import {
  Alert, Card, EmptyState, EnumOptions, ErrorAlert, Fact, Field, Modal, PageHeader, Pagination, SelectField, Spinner,
  StatusBadge, Steps, Tabs, TextArea, toast,
} from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';
import { useBlobUrl } from '../../hooks/useBlobUrl';
import { useNames } from '../../hooks/useNames';
import {
  AREA_UNIT_LABEL, area, areaWithUnit, convertArea, date, dateTime, humanize, inr, inrShort, perGaj, place, relative, today,
  type AreaUnitKey,
} from '../../lib/format';

const SQ_M_PER_GAJ = 0.83612736;
const SHAPES = ['RECTANGULAR', 'SQUARE', 'L_SHAPED', 'TRIANGULAR', 'IRREGULAR'];
const FACINGS = ['N', 'S', 'E', 'W', 'NE', 'NW', 'SE', 'SW'];
const FACING_LABEL: Record<string, string> = {
  N: 'North', S: 'South', E: 'East', W: 'West', NE: 'North-east', NW: 'North-west', SE: 'South-east', SW: 'South-west',
};
const AREA_LABELS = AREA_UNIT_LABEL as Record<string, string>;

/* ==========================================================================
   Plot list
   ========================================================================== */

type StatusTab = PlotStatus | '';
const STATUS_TABS: { value: StatusTab; label: string }[] = [
  { value: '', label: 'All plots' },
  { value: 'DRAFT', label: 'Drafts' },
  { value: 'KYC_SUBMITTED', label: 'Under verification' },
  { value: 'REJECTED', label: 'Needs changes' },
  { value: 'VERIFIED', label: 'Verified' },
  { value: 'LISTED', label: 'Listed' },
  { value: 'SOLD', label: 'Sold' },
  { value: 'WITHDRAWN', label: 'Withdrawn' },
];

export function PlotsPage() {
  const navigate = useNavigate();
  const [status, setStatus] = useState<StatusTab>('');
  const [search, setSearch] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(0);
  useEffect(() => {
    const t = setTimeout(() => { setQuery(search.trim()); setPage(0); }, 300);
    return () => clearTimeout(t);
  }, [search]);
  const { data, error, loading } = useApiData(() => plotApi.list({ status, search: query || undefined, page }), [status, query, page]);
  const name = useNames(data?.content.flatMap((p) => [p.ownerUserId, p.registeredByUserId]) ?? []);

  return (
    <section>
      <PageHeader title="Plots" subtitle="Land registered by owners online or by our office on their behalf."
        actions={<Can permission="PROPERTY_CREATE"><Link className="button primary" to="/admin/plots/new"><Icon name="plus" /> Register a plot</Link></Can>} />
      <Tabs tabs={STATUS_TABS} value={status} onChange={(v) => { setStatus(v); setPage(0); }} />
      <div className="filters">
        <label className="field" style={{ flex: '1 1 320px' }}>
          <span>Search</span>
          <input type="search" placeholder="Plot code, title, village, district or khasra no." value={search}
            onChange={(e) => setSearch(e.target.value)} />
        </label>
      </div>
      <ErrorAlert error={error} />
      {loading && !data && <Spinner />}
      {data && data.content.length === 0 && (
        <EmptyState icon="plot" title="No plots here"
          action={<Can permission="PROPERTY_CREATE"><Link className="button primary" to="/admin/plots/new">Register a plot</Link></Can>}>
          {query ? `Nothing matches “${query}”.` : 'Plots you register or can see in your team appear here.'}
        </EmptyState>
      )}
      {data && data.content.length > 0 && (
        <>
          <div className="table-wrap">
            <table>
              <thead><tr><th>Plot</th><th>Location</th><th>Area</th><th>Asking price</th><th>Owner</th><th>Registered by</th><th>Status</th><th>Created</th></tr></thead>
              <tbody>
                {data.content.map((p) => (
                  <tr key={p.id} className="clickable" onClick={() => navigate(`/admin/plots/${p.id}`)}>
                    <td><Link to={`/admin/plots/${p.id}`} className="strong" onClick={(e) => e.stopPropagation()}>{p.plotCode}</Link>
                      <span className="sub">{p.title ?? humanize(p.plotType)}</span></td>
                    <td>{place(p.village, p.district)}<span className="sub">{p.state}</span></td>
                    <td className="nowrap">{areaWithUnit(p.area, p.areaUnit)}<span className="sub">{area(p.areaSqM)}</span></td>
                    <td className="nowrap">{inrShort(p.askingPrice)}</td>
                    <td>{name(p.ownerUserId)}</td>
                    <td>{p.registeredByUserId ? name(p.registeredByUserId) : <span className="muted">Owner (online)</span>}</td>
                    <td><StatusBadge status={p.status} label={humanize(p.status)} /></td>
                    <td className="nowrap">{date(p.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pagination page={data} onPage={setPage} />
        </>
      )}
    </section>
  );
}

/* ==========================================================================
   Register a plot (wizard)
   ========================================================================== */

interface PlotForm {
  title: string; description: string; plotType: PlotKind; area: string; areaUnit: AreaUnit; askingPrice: string;
  addressLine: string; village: string; tehsil: string; district: string; state: string; postalCode: string; landmark: string;
  latitude: string; longitude: string; khasraNumber: string; khataNumber: string; surveyNumber: string; plotNumber: string;
  registryNumber: string; shape: string; facing: string; cornerPlot: boolean; roadWidthFt: string; marketValue: string;
  governmentRate: string;
}

const EMPTY_FORM: PlotForm = {
  title: '', description: '', plotType: 'RESIDENTIAL', area: '', areaUnit: 'GAJ', askingPrice: '', addressLine: '', village: '',
  tehsil: '', district: '', state: '', postalCode: '', landmark: '', latitude: '', longitude: '', khasraNumber: '',
  khataNumber: '', surveyNumber: '', plotNumber: '', registryNumber: '', shape: '', facing: '', cornerPlot: false,
  roadWidthFt: '', marketValue: '', governmentRate: '',
};

function toInput(f: PlotForm): PlotInput {
  const text = (v: string) => v.trim() || undefined;
  const num = (v: string) => (v.trim() === '' ? undefined : Number(v));
  return {
    title: text(f.title), description: text(f.description), plotType: f.plotType, area: Number(f.area), areaUnit: f.areaUnit,
    askingPrice: num(f.askingPrice), addressLine: text(f.addressLine), village: text(f.village), tehsil: text(f.tehsil),
    district: text(f.district), state: f.state.trim(), postalCode: text(f.postalCode), landmark: text(f.landmark),
    latitude: num(f.latitude), longitude: num(f.longitude), khasraNumber: text(f.khasraNumber), khataNumber: text(f.khataNumber),
    surveyNumber: text(f.surveyNumber), plotNumber: text(f.plotNumber), registryNumber: text(f.registryNumber),
    shape: text(f.shape), facing: text(f.facing), cornerPlot: f.cornerPlot, roadWidthFt: num(f.roadWidthFt),
    marketValue: num(f.marketValue), governmentRate: num(f.governmentRate),
  };
}

export function NewPlotPage() {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const preset = params.get('customer');
  const [owner, setOwner] = useState<PickedCustomer | null>(
    preset ? { userId: Number(preset), name: params.get('name') || `Customer #${preset}` } : null);
  const [step, setStep] = useState(preset ? 1 : 0);
  const [form, setForm] = useState<PlotForm>(EMPTY_FORM);
  const [locating, setLocating] = useState(false);
  const action = useAction();
  const set = <K extends keyof PlotForm>(key: K) => (e: { target: { value: string } }) =>
    setForm((f) => ({ ...f, [key]: e.target.value as PlotForm[K] }));

  const hasRecord = !!(form.khasraNumber.trim() || form.surveyNumber.trim() || form.plotNumber.trim());
  const latLngMismatch = (form.latitude.trim() === '') !== (form.longitude.trim() === '');
  const sqM = form.area ? Number(form.area) * ({ GAJ: SQ_M_PER_GAJ, SQ_FT: 0.09290304, SQ_METER: 1, ACRE: 4046.8564224,
    HECTARE: 10000, BIGHA: 2529.285264 } as Record<string, number>)[form.areaUnit]! : 0;

  function locate() {
    if (!navigator.geolocation) return;
    setLocating(true);
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setForm((f) => ({ ...f, latitude: pos.coords.latitude.toFixed(6), longitude: pos.coords.longitude.toFixed(6) }));
        setLocating(false);
      },
      () => setLocating(false), { enableHighAccuracy: true, timeout: 10000 });
  }

  async function create(e: FormEvent) {
    e.preventDefault();
    if (!owner) return;
    const plot = await action.run(() => plotApi.create(toInput(form), owner.userId));
    if (plot) {
      toast(`${plot.summary.plotCode} registered. Now upload the documents.`);
      navigate(`/admin/plots/${plot.summary.id}`);
    }
  }

  return (
    <section>
      <PageHeader title="Register a plot" back={{ to: '/admin/plots', label: 'Plots' }}
        subtitle="Register land for an owner who came to the office. Documents and photos are added on the next screen." />
      <Steps steps={['Owner', 'Land details', 'Documents & photos']} current={step} />

      {step === 0 && (
        <Card title="Who owns this land?">
          <CustomerPicker label="Owner" value={owner} onChange={setOwner} />
          <div className="actions">
            <button className="primary" disabled={!owner} onClick={() => setStep(1)}>Continue <Icon name="arrowRight" size={16} /></button>
          </div>
        </Card>
      )}

      {step === 1 && owner && (
        <form onSubmit={create}>
          <div className="split">
            <div>
              <Card title="Basics">
                <Field label="Title" placeholder="e.g. 200 gaj corner plot near Sanganer bypass" value={form.title} onChange={set('title')}
                  maxLength={150} hint="Shown to buyers once the plot is listed." />
                <div className="grid-3">
                  <SelectField label="Land type" required value={form.plotType} onChange={set('plotType')}>
                    <EnumOptions values={PLOT_KINDS} />
                  </SelectField>
                  <Field label="Area" required type="number" min={0.01} step="0.01" value={form.area} onChange={set('area')} />
                  <SelectField label="Unit" required value={form.areaUnit} onChange={set('areaUnit')}>
                    <EnumOptions values={AREA_UNITS} labels={AREA_LABELS} />
                  </SelectField>
                </div>
                {sqM > 0 && <p className="muted small">≈ {area(sqM)} · {area(sqM, 'SQ_FT')} · {area(sqM, 'SQ_METER')}</p>}
                <Field label="Asking price (₹)" type="number" min={0} value={form.askingPrice} onChange={set('askingPrice')}
                  hint={form.askingPrice ? `${inr(Number(form.askingPrice))} · ${perGaj(Number(form.askingPrice), sqM)}` : 'What the owner expects.'} />
                <TextArea label="Description" value={form.description} onChange={set('description')} maxLength={5000}
                  placeholder="Road access, nearby landmarks, water and electricity, boundary wall…" />
              </Card>
              <Card title="Location">
                <LocationFields value={form} showCity={false} villageLabel="Village / colony"
                  onChange={(patch) => setForm({ ...form, ...patch } as typeof form)} />
                <div className="grid-2">
                  <Field label="Address line" value={form.addressLine} onChange={set('addressLine')} />
                  <Field label="Landmark" value={form.landmark} onChange={set('landmark')} />
                </div>
                <div className="grid-3" style={{ alignItems: 'end' }}>
                  <Field label="Latitude" type="number" step="any" min={-90} max={90} value={form.latitude} onChange={set('latitude')} />
                  <Field label="Longitude" type="number" step="any" min={-180} max={180} value={form.longitude} onChange={set('longitude')} />
                  <div className="field">
                    <button type="button" onClick={locate} disabled={locating}><Icon name="compass" /> {locating ? 'Locating…' : 'Use my location'}</button>
                  </div>
                </div>
                {latLngMismatch && <Alert kind="warning">Enter both latitude and longitude, or neither.</Alert>}
                <p className="muted small">Exact coordinates are shown to a buyer only after they pay the token; the public listing shows an approximate area.</p>
              </Card>
              <Card title="Land records">
                <div className="grid-3">
                  <Field label="Khasra no." value={form.khasraNumber} onChange={set('khasraNumber')} maxLength={50} />
                  <Field label="Khata no." value={form.khataNumber} onChange={set('khataNumber')} maxLength={50} />
                  <Field label="Survey no." value={form.surveyNumber} onChange={set('surveyNumber')} maxLength={50} />
                  <Field label="Plot no." value={form.plotNumber} onChange={set('plotNumber')} maxLength={50} />
                  <Field label="Registry no." value={form.registryNumber} onChange={set('registryNumber')} maxLength={50} />
                </div>
                {!hasRecord && <p className="muted small">At least one of khasra, survey or plot number is needed before the plot can be submitted.</p>}
              </Card>
              <Card title="Features & valuation">
                <div className="grid-3">
                  <SelectField label="Shape" value={form.shape} onChange={set('shape')}>
                    <option value="">Not recorded</option><EnumOptions values={SHAPES} />
                  </SelectField>
                  <SelectField label="Facing" value={form.facing} onChange={set('facing')}>
                    <option value="">Not recorded</option><EnumOptions values={FACINGS} labels={FACING_LABEL} />
                  </SelectField>
                  <Field label="Road width (ft)" type="number" min={0} step="0.5" value={form.roadWidthFt} onChange={set('roadWidthFt')} />
                  <Field label="Market value (₹)" type="number" min={0} value={form.marketValue} onChange={set('marketValue')} />
                  <Field label="Government (DLC) rate (₹)" type="number" min={0} value={form.governmentRate} onChange={set('governmentRate')} />
                </div>
                <label className="checkbox"><input type="checkbox" checked={form.cornerPlot}
                  onChange={(e) => setForm({ ...form, cornerPlot: e.target.checked })} /> Corner plot</label>
              </Card>
            </div>
            <aside className="sticky">
              <Card title="Owner">
                <CustomerPicker label="Owner" value={owner} onChange={(c) => { setOwner(c); if (!c) setStep(0); }} />
              </Card>
              <Card title="Next">
                <p className="muted small">The plot is saved as a draft. On the next screen upload the sale deed, registry,
                  owner's ID and address proof, then submit it for verification.</p>
                <ErrorAlert error={action.error} />
                <button type="submit" className="primary wide" disabled={action.busy || latLngMismatch || !form.area || !form.state.trim()}>
                  Save draft & add documents
                </button>
                <button type="button" className="ghost wide" onClick={() => setStep(0)}>Back</button>
              </Card>
            </aside>
          </div>
        </form>
      )}
    </section>
  );
}

/* ==========================================================================
   Plot workspace
   ========================================================================== */

const PROGRESS: PlotStatus[] = ['DRAFT', 'KYC_SUBMITTED', 'VERIFIED', 'LISTED', 'SOLD'];
const PROGRESS_LABEL = ['Draft', 'Submitted', 'Verified', 'Listed', 'Sold'];

function progressIndex(status: PlotStatus): number {
  if (status === 'REJECTED') return 0;
  if (status === 'SOLD') return PROGRESS.length;
  const i = PROGRESS.indexOf(status);
  return i < 0 ? 0 : i;
}

export function PlotWorkspacePage() {
  const { id = '' } = useParams();
  const { user, hasPermission } = useAuth();
  const { data: p, error, loading, reload } = useApiData(() => plotApi.get(id), [id]);
  const name = useNames(p ? [p.summary.ownerUserId, p.summary.registeredByUserId, ...p.history.map((h) => h.changedBy)] : []);

  if (loading && !p) return <Spinner />;
  if (!p) return <><PageHeader title="Plot" back={{ to: '/admin/plots', label: 'Plots' }} /><ErrorAlert error={error} /></>;

  const s = p.summary;
  const editable = s.status === 'DRAFT' || s.status === 'REJECTED';
  const interested = user != null && (user.id === s.ownerUserId || user.id === s.registeredByUserId);
  const reviewer = hasPermission('PROPERTY_APPROVE');

  return (
    <section>
      <PageHeader back={{ to: hasPermission('PROPERTY_UPDATE') ? '/admin/plots' : '/admin/verification', label: hasPermission('PROPERTY_UPDATE') ? 'Plots' : 'Verification desk' }}
        title={s.plotCode} badge={<StatusBadge status={s.status} label={humanize(s.status)} />}
        subtitle={<>{s.title ?? humanize(s.plotType)} · <Icon name="pin" size={13} /> {place(s.village, s.district, s.state)}</>}
        actions={s.status === 'LISTED' && <Link className="button" to="/admin/listings"><Icon name="tag" /> Listings</Link>} />

      <Steps steps={PROGRESS_LABEL} current={progressIndex(s.status)} />
      {s.status === 'REJECTED' && p.rejectionReason && (
        <Alert kind="warning"><strong>Sent back for changes:</strong> {p.rejectionReason}. Fix the documents or details and submit again.</Alert>
      )}
      {s.status === 'WITHDRAWN' && <Alert kind="info">This plot was withdrawn and is closed.</Alert>}

      {/* The desk gets the full width: documents and the 32 checks side by side. */}
      {s.status === 'KYC_SUBMITTED' && reviewer && !interested && <VerificationDesk plot={p} onChange={reload} />}

      <div className="split wide-side">
        <div>
          <LandFacts plot={p} />
          {s.status === 'KYC_SUBMITTED' && reviewer && interested && (
            <Alert kind="warning"><strong>Maker-checker:</strong> you {user?.id === s.ownerUserId ? 'own' : 'registered'} this plot, so another reviewer must verify it.</Alert>
          )}
          {s.status === 'KYC_SUBMITTED' && !reviewer && (
            <Alert kind="info">Submitted {relative(p.kycSubmittedAt)}. A reviewer is checking the documents and the land; you'll see the result here.</Alert>
          )}
          <DocumentsCard plot={p} editable={editable} onChange={reload} />
          <PhotosCard plot={p} onChange={reload} />
          {s.status === 'VERIFIED' && reviewer && !interested && <CreateListingCard plot={p} />}
          {s.status === 'VERIFIED' && reviewer && interested && (
            <Alert kind="info">You registered this plot, so another reviewer creates its listing (maker-checker).</Alert>
          )}
        </div>
        <aside>
          <Card title="People">
            <dl className="facts">
              <dt>Owner</dt><dd>{name(s.ownerUserId)}</dd>
              <dt>Registered by</dt><dd>{s.registeredByUserId ? name(s.registeredByUserId) : 'Owner, online'}</dd>
              <dt>Channel</dt><dd>{s.onboardType === 'ASSISTED' ? 'Office (assisted)' : 'Website (self)'}</dd>
              <dt>Registered</dt><dd>{date(s.createdAt)}</dd>
              {p.kycSubmittedAt && <><dt>Submitted</dt><dd>{dateTime(p.kycSubmittedAt)}</dd></>}
              {p.verifiedAt && <><dt>Verified</dt><dd>{dateTime(p.verifiedAt)}</dd></>}
            </dl>
          </Card>
          {editable && <SubmitCard plot={p} onChange={reload} />}
          {(['DRAFT', 'REJECTED', 'VERIFIED', 'KYC_SUBMITTED'] as PlotStatus[]).includes(s.status) && (
            <Can permission="PROPERTY_UPDATE"><WithdrawCard plotId={id} onChange={reload} /></Can>
          )}
          {s.status !== 'WITHDRAWN' && <Can permission="PORTFOLIO_VALUE"><ValuationCard plotId={id} /></Can>}
          <Card title="History">
            <ol className="timeline">
              {[...p.history].reverse().map((h, i) => (
                <li key={i}>
                  <div className="what">{h.from ? `${humanize(h.from)} → ${humanize(h.to)}` : humanize(h.to)}</div>
                  {h.reason && <div className="small">{h.reason}</div>}
                  <div className="when">{dateTime(h.at)}{h.changedBy ? ` · ${name(h.changedBy)}` : ''}</div>
                </li>
              ))}
            </ol>
          </Card>
        </aside>
      </div>
    </section>
  );
}

function LandFacts({ plot: p }: { plot: PlotDetail }) {
  const s = p.summary;
  const unit = s.areaUnit as AreaUnitKey;
  return (
    <Card title="Land">
      <div className="fact-grid">
        <Fact label="Type">{humanize(s.plotType)}</Fact>
        <Fact label="Area">{areaWithUnit(s.area, s.areaUnit)}</Fact>
        {unit !== 'GAJ' && <Fact label="In gaj">{area(s.areaSqM)}</Fact>}
        <Fact label="Sq ft / sq m">{Math.round(convertArea(s.areaSqM, 'SQ_FT')).toLocaleString('en-IN')} / {Math.round(s.areaSqM).toLocaleString('en-IN')}</Fact>
        <Fact label="Asking price">{inrShort(s.askingPrice)}</Fact>
        <Fact label="Per gaj">{perGaj(s.askingPrice, s.areaSqM)}</Fact>
        {p.marketValue != null && <Fact label="Market value">{inrShort(p.marketValue)}</Fact>}
        {p.governmentRate != null && <Fact label="Govt. rate">{inrShort(p.governmentRate)}</Fact>}
        <Fact label="Khasra / Khata">{p.khasraNumber ?? '—'} / {p.khataNumber ?? '—'}</Fact>
        <Fact label="Survey / Plot no.">{p.surveyNumber ?? '—'} / {p.plotNumber ?? '—'}</Fact>
        {p.facing && <Fact label="Facing">{FACING_LABEL[p.facing] ?? p.facing}</Fact>}
        {p.shape && <Fact label="Shape">{humanize(p.shape)}</Fact>}
        {p.roadWidthFt != null && <Fact label="Road width">{p.roadWidthFt} ft</Fact>}
        {p.cornerPlot && <Fact label="Corner plot">Yes</Fact>}
      </div>
      {(p.addressLine || p.landmark || p.postalCode || p.tehsil) && (
        <p className="muted small" style={{ marginTop: '0.8rem' }}>
          <Icon name="pin" size={13} /> {place(p.addressLine, s.village, p.tehsil, s.district, s.state, p.postalCode)}
          {p.landmark && ` · near ${p.landmark}`}
        </p>
      )}
      {p.latitude != null && (
        <p className="small"><a href={`https://maps.google.com/?q=${p.latitude},${p.longitude}`} target="_blank" rel="noreferrer">
          <Icon name="map" size={14} /> Open {p.latitude}, {p.longitude} in Maps</a></p>
      )}
      {p.description && <p style={{ marginTop: '0.6rem' }}>{p.description}</p>}
    </Card>
  );
}

/* --- Documents (owner side) --------------------------------------------- */

function DocumentsCard({ plot: p, editable, onChange }: { plot: PlotDetail; editable: boolean; onChange: () => void }) {
  const id = p.summary.id;
  const [doc, setDoc] = useState<{ type: DocumentType; file?: File; idKind: string; idNumber: string }>(
    { type: p.missingDocuments[0] ?? 'SALE_DEED', idKind: 'AADHAAR', idNumber: '' });
  const [fileKey, setFileKey] = useState(0);
  const action = useAction();
  const present = (type: DocumentType) => p.documents.some((d) => d.type === type && d.status !== 'REJECTED');

  async function upload(e: FormEvent) {
    e.preventDefault();
    if (!doc.file) return;
    const file = doc.file;
    const identity = doc.type === 'IDENTITY_PROOF';
    if (await action.run(() => plotApi.upload(id, doc.type, file, identity ? doc.idKind : undefined, identity ? doc.idNumber : undefined))) {
      toast(`${humanize(doc.type)} uploaded`);
      setDoc({ ...doc, file: undefined, idNumber: '' });
      setFileKey((k) => k + 1);
      onChange();
    }
  }

  return (
    <Card title="KYC documents" actions={<span className="muted small">{p.documents.length} file(s)</span>}>
      {editable && (
        <div className="chips" style={{ marginBottom: '0.9rem' }}>
          {REQUIRED_DOCUMENTS.map((t) => (
            <span key={t} className={`badge ${present(t) ? 'tone-green' : 'tone-amber'}`}>
              {present(t) ? '✓' : '•'} {humanize(t)}
            </span>
          ))}
        </div>
      )}
      {p.documents.length === 0 && <p className="muted">No documents yet.</p>}
      {p.documents.map((d) => (
        <div key={d.id} className="doc-tile">
          <span className="doc-icon"><Icon name={d.type === 'IDENTITY_PROOF' ? 'idcard' : 'doc'} /></span>
          <div className="doc-body">
            <strong>{humanize(d.type)} {d.idDocumentKind && <span className="muted">· {humanize(d.idDocumentKind)} {d.idNumberMasked}</span>}</strong>
            <span className="muted small">{d.fileName ?? 'file'} · {(d.sizeBytes / 1024).toFixed(0)} KB{d.reviewNote ? ` · “${d.reviewNote}”` : ''}</span>
          </div>
          <StatusBadge status={d.status} label={humanize(d.status)} />
          <button type="button" className="ghost icon-only" title="Download" aria-label={`Download ${humanize(d.type)}`}
            onClick={() => void action.run(() => downloadFile(plotApi.fileUrl(id, d.id), d.fileName ?? 'document'))}>
            <Icon name="download" />
          </button>
          {editable && (
            <button type="button" className="ghost icon-only" title="Remove" aria-label={`Remove ${humanize(d.type)}`}
              onClick={async () => { if (await action.run(() => plotApi.deleteDocument(id, d.id), 'Removed')) onChange(); }}>
              <Icon name="trash" />
            </button>
          )}
        </div>
      ))}
      {editable && (
        <Can permission="PROPERTY_UPDATE">
          <form className="card soft" style={{ marginTop: '0.8rem', marginBottom: 0 }} onSubmit={upload}>
            <h3>Upload a document</h3>
            <div className="grid-2">
              <SelectField label="Document" value={doc.type} onChange={(e) => setDoc({ ...doc, type: e.target.value as DocumentType })}>
                <EnumOptions values={DOCUMENT_TYPES} />
              </SelectField>
              <label className="field">
                <span>File (PDF, JPG, PNG, WEBP · up to 10 MB)</span>
                <input key={fileKey} type="file" accept="application/pdf,image/jpeg,image/png,image/webp"
                  onChange={(e) => setDoc({ ...doc, file: e.target.files?.[0] })} />
              </label>
              {doc.type === 'IDENTITY_PROOF' && <>
                <SelectField label="ID type" value={doc.idKind} onChange={(e) => setDoc({ ...doc, idKind: e.target.value })}>
                  <EnumOptions values={ID_KINDS} />
                </SelectField>
                <Field label="ID number" required value={doc.idNumber} onChange={(e) => setDoc({ ...doc, idNumber: e.target.value })}
                  autoComplete="off" hint="Stored encrypted; only the last 4 characters are shown." />
              </>}
            </div>
            <ErrorAlert error={action.error} />
            <button type="submit" className="primary" disabled={action.busy || !doc.file || (doc.type === 'IDENTITY_PROOF' && !doc.idNumber.trim())}>
              <Icon name="upload" /> Upload
            </button>
          </form>
        </Can>
      )}
      {!editable && <ErrorAlert error={action.error} />}
    </Card>
  );
}

function SubmitCard({ plot: p, onChange }: { plot: PlotDetail; onChange: () => void }) {
  const action = useAction();
  const hasRecord = !!(p.khasraNumber || p.surveyNumber || p.plotNumber);
  const ready = p.missingDocuments.length === 0 && hasRecord;
  return (
    <Can permission="PROPERTY_UPDATE">
      <Card title="Submit for verification">
        <ul className="plain-list small">
          <li>{p.missingDocuments.length === 0 ? '✓' : '•'} Sale deed, registry, owner ID and address proof
            {p.missingDocuments.length > 0 && <span className="muted"> — missing {p.missingDocuments.map(humanize).join(', ')}</span>}</li>
          <li>{hasRecord ? '✓' : '•'} Khasra, survey or plot number</li>
          <li>{p.media.length > 0 ? '✓' : '•'} Photos <span className="muted">(recommended)</span></li>
        </ul>
        <ErrorAlert error={action.error} />
        <button className="primary wide" disabled={!ready || action.busy}
          onClick={async () => { if (await action.run(() => plotApi.submit(p.summary.id))) { toast('Submitted for verification'); onChange(); } }}>
          <Icon name="shield" /> Submit for verification
        </button>
      </Card>
    </Can>
  );
}

function WithdrawCard({ plotId, onChange }: { plotId: string; onChange: () => void }) {
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState('');
  const action = useAction();
  return (
    <>
      <button className="danger wide" onClick={() => setOpen(true)}>Withdraw plot</button>
      {open && (
        <Modal title="Withdraw this plot?" onClose={() => setOpen(false)}
          footer={<>
            <button className="ghost" onClick={() => setOpen(false)}>Keep it</button>
            <button className="danger" disabled={!reason.trim() || action.busy} onClick={async () => {
              if (await action.run(() => plotApi.withdraw(plotId, reason.trim()))) { setOpen(false); toast('Plot withdrawn'); onChange(); }
            }}>Withdraw</button>
          </>}>
          <p>Withdrawing is final — the owner would have to register the land again. A listed plot must have its listing closed first.</p>
          <TextArea label="Reason" required value={reason} onChange={(e) => setReason(e.target.value)} maxLength={500} />
          <ErrorAlert error={action.error} />
        </Modal>
      )}
    </>
  );
}

function ValuationCard({ plotId }: { plotId: string }) {
  const [value, setValue] = useState('');
  const [source, setSource] = useState('MARKET_SURVEY');
  const action = useAction();
  return (
    <Card title="Market valuation">
      <form onSubmit={async (e) => {
        e.preventDefault();
        if (await action.run(() => portfolioApi.value(plotId, Number(value), today(), source))) { toast('Valuation recorded'); setValue(''); }
      }}>
        <Field label="Current value (₹)" type="number" min={1} required value={value} onChange={(e) => setValue(e.target.value)}
          hint={value ? inr(Number(value)) : 'Updates the gain shown in buyers’ portfolios.'} />
        <SelectField label="Source" value={source} onChange={(e) => setSource(e.target.value)}>
          <EnumOptions values={['MARKET_SURVEY', 'GOVERNMENT_RATE', 'MANUAL']} />
        </SelectField>
        <ErrorAlert error={action.error} />
        <button type="submit" disabled={action.busy}>Record valuation</button>
      </form>
    </Card>
  );
}

/* --- Photos ------------------------------------------------------------- */

function MediaThumb({ plotId, media, onDelete }: { plotId: string; media: PlotMedia; onDelete?: () => void }) {
  const url = useBlobUrl(plotApi.mediaFileUrl(plotId, media.id));
  return (
    <figure style={{ margin: 0, position: 'relative', borderRadius: 8, overflow: 'hidden', background: 'var(--bg-sunken)', aspectRatio: '4 / 3' }}>
      {media.kind === 'VIDEO'
        ? (url ? <video src={url} style={{ width: '100%', height: '100%', objectFit: 'cover' }} muted /> : null)
        : (url ? <img src={url} alt={media.caption ?? 'Plot photo'} style={{ width: '100%', height: '100%', objectFit: 'cover' }} /> : null)}
      {media.cover && <span className="badge plain tone-green" style={{ position: 'absolute', left: 6, top: 6 }}>Cover</span>}
      {onDelete && (
        <button type="button" className="icon-only sm" aria-label="Remove photo" onClick={onDelete}
          style={{ position: 'absolute', right: 6, top: 6, background: 'rgba(255,255,255,0.9)' }}><Icon name="trash" size={14} /></button>
      )}
    </figure>
  );
}

function PhotosCard({ plot: p, onChange }: { plot: PlotDetail; onChange: () => void }) {
  const id = p.summary.id;
  const { hasPermission } = useAuth();
  const canUpload = hasPermission('PROPERTY_IMAGE_UPLOAD') && p.summary.status !== 'SOLD' && p.summary.status !== 'WITHDRAWN';
  const [cover, setCover] = useState(false);
  const [fileKey, setFileKey] = useState(0);
  const action = useAction();
  return (
    <Card title="Photos & video" actions={<span className="muted small">{p.media.length} / 40</span>}>
      {p.media.length === 0 && <p className="muted">No photos yet. Plots with photos get far more enquiries.</p>}
      {p.media.length > 0 && (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(140px, 1fr))', gap: '0.5rem', marginBottom: '0.8rem' }}>
          {p.media.map((m) => (
            <MediaThumb key={m.id} plotId={id} media={m} onDelete={canUpload ? async () => {
              if (await action.run(() => plotApi.deleteMedia(id, m.id))) onChange();
            } : undefined} />
          ))}
        </div>
      )}
      {canUpload && (
        <div className="dropzone">
          <Icon name="camera" size={22} />
          <p className="small" style={{ margin: '0.4rem 0' }}>JPG, PNG, WEBP or HEIC up to 10 MB · MP4 / MOV video up to 100 MB</p>
          <div className="actions" style={{ justifyContent: 'center' }}>
            <input key={fileKey} type="file" accept="image/*,video/mp4,video/quicktime" aria-label="Add a photo" style={{ maxWidth: 280 }}
              onChange={async (e) => {
                const file = e.target.files?.[0];
                if (file && await action.run(() => plotApi.uploadMedia(id, file, { cover }))) {
                  toast('Photo added'); setFileKey((k) => k + 1); onChange();
                }
              }} />
            <label className="checkbox"><input type="checkbox" checked={cover} onChange={(e) => setCover(e.target.checked)} /> Make it the cover</label>
          </div>
        </div>
      )}
      <ErrorAlert error={action.error} />
    </Card>
  );
}

/* --- Verification desk ---------------------------------------------------- */

const CHECK_GROUPS: { title: string; codes: string[] }[] = [
  { title: 'Title & ownership', codes: ['ORIGINAL_SALE_DEED_SEEN', 'TITLE_CLEAR', 'MOTHER_DEED_VERIFIED', 'OWNERSHIP_CHAIN_VERIFIED',
    'OWNER_NAME_IN_GOVT_RECORDS', 'JAMABANDI_VERIFIED', 'KHASRA_VERIFIED', 'MUTATION_COMPLETED', 'POWER_OF_ATTORNEY_VALID'] },
  { title: 'Encumbrances & disputes', codes: ['ENCUMBRANCE_CERTIFICATE_CHECKED', 'NO_LOAN_ON_PROPERTY', 'NO_LEGAL_DISPUTES',
    'COURT_CASES_CHECKED', 'NO_PENDING_DUES', 'PROPERTY_TAX_CLEARED'] },
  { title: 'Approvals & land use', codes: ['LAND_TYPE_CONFIRMED', 'CLU_APPROVED', 'AUTHORITY_APPROVED', 'LAYOUT_APPROVED',
    'COLONY_LEGAL', 'RERA_REGISTERED', 'ALLOTMENT_LETTER_AVAILABLE', 'POSSESSION_LETTER_AVAILABLE', 'NOCS_COLLECTED'] },
  { title: 'Site', codes: ['SITE_VISITED', 'BOUNDARY_VERIFIED', 'ROAD_ACCESS_AVAILABLE', 'NO_ENCROACHMENT',
    'BASIC_INFRASTRUCTURE_AVAILABLE', 'LOCAL_INQUIRY_DONE'] },
  { title: 'Professional review', codes: ['LAWYER_VERIFIED', 'BANK_LOAN_ELIGIBLE'] },
];

interface MergedCheck extends CheckDefinition { result?: CheckResult; note?: string }

/** Approval needs every required document accepted, nothing pending, all mandatory checks passed (or N/A) and no failure. */
export function approvalBlockers(plot: PlotDetail, checks: MergedCheck[]): string[] {
  const blockers: string[] = [];
  REQUIRED_DOCUMENTS.filter((t) => !plot.documents.some((d) => d.type === t && d.status === 'ACCEPTED'))
    .forEach((t) => blockers.push(`${humanize(t)} not accepted`));
  if (plot.documents.some((d) => d.status === 'PENDING')) blockers.push('Some documents are not reviewed yet');
  const open = checks.filter((c) => c.mandatory && c.result !== 'PASS' && c.result !== 'NOT_APPLICABLE').length;
  if (open > 0) blockers.push(`${open} mandatory check(s) not passed`);
  if (checks.some((c) => c.result === 'FAIL')) blockers.push('A check failed');
  return blockers;
}

function NoteModal({ title, label, confirm, danger, onClose, onSubmit }: {
  title: string; label: string; confirm: string; danger?: boolean; onClose: () => void; onSubmit: (note: string) => Promise<boolean>;
}) {
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  return (
    <Modal title={title} onClose={onClose} footer={<>
      <button className="ghost" onClick={onClose}>Cancel</button>
      <button className={danger ? 'danger' : 'primary'} disabled={!note.trim() || busy} onClick={async () => {
        setBusy(true);
        const ok = await onSubmit(note.trim());
        setBusy(false);
        if (ok) onClose();
      }}>{confirm}</button>
    </>}>
      <TextArea label={label} required autoFocus value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} />
    </Modal>
  );
}

function VerificationDesk({ plot: p, onChange }: { plot: PlotDetail; onChange: () => void }) {
  const id = p.summary.id;
  const catalog = useApiData(() => plotApi.checks(), []);
  const action = useAction();
  const [revealed, setRevealed] = useState<Record<number, string>>({});
  const [noteFor, setNoteFor] = useState<{ kind: 'doc'; doc: PlotDocument } | { kind: 'check'; code: string; label: string } | { kind: 'reject' } | null>(null);
  const [denied, setDenied] = useState(false);
  /** Results clicked but not yet confirmed by a reload: each check saves on its own, so fast clicking never drops one. */
  const [pending, setPending] = useState<Record<string, CheckResult>>({});

  useEffect(() => {
    setPending((current) => {
      const confirmed = Object.entries(current).filter(([code, result]) => p.checks.find((c) => c.code === code)?.result !== result);
      return confirmed.length === Object.keys(current).length ? current : Object.fromEntries(confirmed);
    });
  }, [p.checks]);

  function setCheck(code: string, result: CheckResult, note?: string) {
    setPending((x) => ({ ...x, [code]: result }));
    (note === undefined ? plotApi.check(id, code, result) : plotApi.check(id, code, result, note))
      .then(() => onChange())
      .catch((e: unknown) => {
        setPending((x) => { const { [code]: _, ...rest } = x; return rest; });
        action.setError(e);
      });
  }

  const checks: MergedCheck[] = useMemo(() => {
    const results = new Map(p.checks.map((c) => [c.code, c]));
    const defs = catalog.data ?? p.checks.map((c) => ({ code: c.code, label: c.label, mandatory: c.mandatory, canBeNotApplicable: !c.mandatory }));
    return defs.map((d) => ({ ...d, result: pending[d.code] ?? results.get(d.code)?.result, note: results.get(d.code)?.note }));
  }, [catalog.data, p.checks, pending]);
  const saving = Object.keys(pending).length > 0;

  const groups = useMemo(() => {
    const known = new Set(CHECK_GROUPS.flatMap((g) => g.codes));
    const list = CHECK_GROUPS.map((g) => ({ title: g.title, items: g.codes.map((c) => checks.find((x) => x.code === c)).filter((x): x is MergedCheck => !!x) }));
    const other = checks.filter((c) => !known.has(c.code));
    if (other.length) list.push({ title: 'Other', items: other });
    return list.filter((g) => g.items.length);
  }, [checks]);

  const mandatory = checks.filter((c) => c.mandatory);
  const passed = mandatory.filter((c) => c.result === 'PASS' || c.result === 'NOT_APPLICABLE').length;
  const blockers = approvalBlockers(p, checks);

  async function act<T>(fn: () => Promise<T>, done?: string): Promise<boolean> {
    const result = await action.run(fn);
    if (result === undefined) return false;
    if (done) toast(done);
    onChange();
    return true;
  }
  useEffect(() => {
    if (action.error instanceof ApiError && action.error.status === 403) setDenied(true);
  }, [action.error]);

  if (denied) {
    return (
      <Alert kind="warning"><strong>Maker-checker:</strong> you can’t review this plot — you own or registered it, or it is outside
        your branch. Another reviewer must verify it.</Alert>
    );
  }

  return (
    <Card title={<h2><Icon name="shield" /> Verification desk</h2>}
      actions={<span className="muted small">Submitted {relative(p.kycSubmittedAt)}</span>}>
      <div className="grid-2" style={{ alignItems: 'start', gap: '1.25rem' }}>
        <div>
          <h3>Documents</h3>
          {p.documents.map((d) => (
            <div key={d.id} className="doc-tile" style={{ flexWrap: 'wrap' }}>
              <span className="doc-icon"><Icon name={d.type === 'IDENTITY_PROOF' ? 'idcard' : 'doc'} /></span>
              <div className="doc-body">
                <strong>{humanize(d.type)}</strong>
                <span className="muted small">
                  {d.idDocumentKind && <>{humanize(d.idDocumentKind)} {revealed[d.id] ?? d.idNumberMasked} {!revealed[d.id] && d.idNumberMasked && (
                    <button type="button" className="link small" onClick={async () => {
                      const r = await action.run(() => plotApi.revealId(id, d.id));
                      if (r) setRevealed((x) => ({ ...x, [d.id]: r.number }));
                    }}>reveal</button>)} · </>}
                  {d.reviewNote ? `“${d.reviewNote}”` : d.fileName}
                </span>
              </div>
              <StatusBadge status={d.status} label={humanize(d.status)} />
              <div className="actions tight" style={{ width: '100%', justifyContent: 'flex-end' }}>
                <button type="button" className="sm ghost" onClick={() => void action.run(() => downloadFile(plotApi.fileUrl(id, d.id), d.fileName ?? 'document'))}>
                  <Icon name="download" size={15} /> Open</button>
                <button type="button" className="sm" disabled={d.status === 'ACCEPTED' || action.busy}
                  onClick={() => void act(() => plotApi.reviewDocument(id, d.id, 'ACCEPTED'))}>Accept</button>
                <button type="button" className="sm danger" disabled={d.status === 'REJECTED' || action.busy}
                  onClick={() => setNoteFor({ kind: 'doc', doc: d })}>Reject</button>
              </div>
            </div>
          ))}
          {p.documents.length === 0 && <p className="muted">No documents uploaded.</p>}
        </div>
        <div>
          <div className="card-header" style={{ marginBottom: '0.4rem' }}>
            <h3 style={{ margin: 0 }}>32-point land check</h3>
            <span className="small strong">{passed} of {mandatory.length} mandatory checks passed</span>
          </div>
          <div className="progress" style={{ marginBottom: '1rem' }}><span style={{ width: `${mandatory.length ? (passed / mandatory.length) * 100 : 0}%` }} /></div>
          {catalog.loading && !catalog.data && <Spinner label="Loading checklist…" />}
          {groups.map((g) => (
            <div key={g.title} className="check-group">
              <h3>{g.title}</h3>
              {g.items.map((c) => (
                <div key={c.code} className={`check-row ${c.result === 'PASS' ? 'pass' : c.result === 'FAIL' ? 'fail' : ''}`} data-testid={`check-${c.code}`}>
                  <span className="label">{c.label}{c.mandatory && <span className="req" title="Mandatory">*</span>}
                    {c.note && <span className="sub muted small">{c.note}</span>}</span>
                  <div className="segmented" role="group" aria-label={c.label}>
                    <button type="button" className={c.result === 'PASS' ? 'active' : ''} aria-pressed={c.result === 'PASS'}
                      onClick={() => setCheck(c.code, 'PASS')}>Pass</button>
                    <button type="button" className={c.result === 'FAIL' ? 'active' : ''} aria-pressed={c.result === 'FAIL'}
                      onClick={() => setNoteFor({ kind: 'check', code: c.code, label: c.label })}>Fail</button>
                    {c.canBeNotApplicable && (
                      <button type="button" className={c.result === 'NOT_APPLICABLE' ? 'active' : ''} aria-pressed={c.result === 'NOT_APPLICABLE'}
                        onClick={() => setCheck(c.code, 'NOT_APPLICABLE')}>N/A</button>
                    )}
                  </div>
                </div>
              ))}
            </div>
          ))}
        </div>
      </div>
      <hr />
      <ErrorAlert error={action.error} />
      {blockers.length > 0 && <p className="muted small">Before approving: {blockers.join(' · ')}</p>}
      <div className="actions">
        <button className="primary lg" disabled={blockers.length > 0 || action.busy || saving}
          onClick={() => void act(() => plotApi.approve(id), 'Plot verified — it can now be listed')}>
          <Icon name="checkCircle" /> Approve plot
        </button>
        <button className="danger lg" disabled={action.busy} onClick={() => setNoteFor({ kind: 'reject' })}>Send back to owner</button>
      </div>
      {noteFor?.kind === 'doc' && (
        <NoteModal title={`Reject ${humanize(noteFor.doc.type)}`} label="What is wrong with it?" confirm="Reject document" danger
          onClose={() => setNoteFor(null)} onSubmit={(note) => act(() => plotApi.reviewDocument(id, noteFor.doc.id, 'REJECTED', note))} />
      )}
      {noteFor?.kind === 'check' && (
        <NoteModal title={`Fail: ${noteFor.label}`} label="What did you find?" confirm="Mark as failed" danger
          onClose={() => setNoteFor(null)} onSubmit={async (note) => { setCheck(noteFor.code, 'FAIL', note); return true; }} />
      )}
      {noteFor?.kind === 'reject' && (
        <NoteModal title="Send the plot back" label="Reason the owner will see" confirm="Reject plot" danger
          onClose={() => setNoteFor(null)} onSubmit={(note) => act(() => plotApi.reject(id, note), 'Plot sent back to the owner')} />
      )}
    </Card>
  );
}

/* --- Create listing -------------------------------------------------------- */

interface UnitRow { label: string; gaj: string; price: string }

export function CreateListingCard({ plot: p }: { plot: PlotDetail }) {
  const navigate = useNavigate();
  const s = p.summary;
  const plotGaj = convertArea(s.areaSqM, 'GAJ');
  const [mode, setMode] = useState<'WHOLE' | 'SHARED'>('WHOLE');
  const [form, setForm] = useState({ title: s.title ?? `${humanize(s.plotType)} plot in ${s.village ?? s.district ?? s.state}`,
    description: p.description ?? '', price: s.askingPrice ? String(s.askingPrice) : '', tokenPercent: '10' });
  const half = Math.floor(plotGaj / 2);
  const [units, setUnits] = useState<UnitRow[]>([
    { label: 'Unit 1', gaj: String(half), price: '' }, { label: 'Unit 2', gaj: String(half), price: '' }]);
  const action = useAction();
  const totalGaj = units.reduce((sum, u) => sum + (Number(u.gaj) || 0), 0);
  const over = totalGaj > plotGaj + 0.01;
  const setUnit = (i: number, key: keyof UnitRow, value: string) => setUnits((list) => list.map((u, j) => (j === i ? { ...u, [key]: value } : u)));

  async function create(e: FormEvent) {
    e.preventDefault();
    const base = { plotId: s.id, title: form.title.trim(), description: form.description.trim() || undefined,
      tokenPercent: Number(form.tokenPercent) || 10 };
    const body = mode === 'WHOLE'
      ? { ...base, saleMode: 'WHOLE' as const, price: Number(form.price) }
      : { ...base, saleMode: 'SHARED' as const, units: units.map((u) => ({ label: u.label.trim() || undefined,
        areaSqM: Math.round(Number(u.gaj) * SQ_M_PER_GAJ * 100) / 100, price: Number(u.price) })) };
    const created = await action.run(() => listingApi.create(body));
    if (created) {
      toast(`${created.listing.listingCode} created as a draft`);
      navigate(`/admin/listings/${created.listing.id}`);
    }
  }

  const sharedValid = units.length >= 2 && units.every((u) => Number(u.gaj) > 0 && Number(u.price) > 0) && !over;
  return (
    <Card title={<h2><Icon name="tag" /> Create the listing</h2>}>
      <form onSubmit={create}>
        <p className="muted small">The plot is verified. Decide how it is sold; the listing starts as a draft you publish after a final look.</p>
        <Field label="Listing title" required maxLength={150} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} />
        <TextArea label="Description" value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} maxLength={5000} />
        <div className="segmented" role="group" aria-label="Sale mode" style={{ marginBottom: '0.9rem' }}>
          <button type="button" className={mode === 'WHOLE' ? 'active' : ''} onClick={() => setMode('WHOLE')}>Sell whole plot</button>
          <button type="button" className={mode === 'SHARED' ? 'active' : ''} onClick={() => setMode('SHARED')}>Split into units</button>
        </div>
        {mode === 'WHOLE' ? (
          <div className="grid-2">
            <Field label="Price (₹)" type="number" required min={1} value={form.price} onChange={(e) => setForm({ ...form, price: e.target.value })}
              hint={form.price ? `${inr(Number(form.price))} · ${perGaj(Number(form.price), s.areaSqM)}` : undefined} />
            <Field label="Booking token (%)" type="number" min={0.5} max={100} step="0.5" value={form.tokenPercent}
              onChange={(e) => setForm({ ...form, tokenPercent: e.target.value })} hint="Paid within 15 minutes to hold the plot." />
          </div>
        ) : (
          <>
            <div className="table-wrap" style={{ marginBottom: '0.6rem' }}>
              <table>
                <thead><tr><th>Unit label</th><th>Area (gaj)</th><th>Price (₹)</th><th>Per gaj</th><th /></tr></thead>
                <tbody>
                  {units.map((u, i) => (
                    <tr key={i}>
                      <td><input aria-label={`Unit ${i + 1} label`} value={u.label} maxLength={50} onChange={(e) => setUnit(i, 'label', e.target.value)} /></td>
                      <td><input aria-label={`Unit ${i + 1} area in gaj`} type="number" min={0.01} step="0.01" value={u.gaj} onChange={(e) => setUnit(i, 'gaj', e.target.value)} /></td>
                      <td><input aria-label={`Unit ${i + 1} price`} type="number" min={1} value={u.price} onChange={(e) => setUnit(i, 'price', e.target.value)} /></td>
                      <td className="nowrap muted small">{Number(u.gaj) > 0 && Number(u.price) > 0 ? inr(Math.round(Number(u.price) / Number(u.gaj))) : '—'}</td>
                      <td><button type="button" className="ghost icon-only" aria-label={`Remove unit ${i + 1}`} disabled={units.length <= 2}
                        onClick={() => setUnits((list) => list.filter((_, j) => j !== i))}><Icon name="trash" size={15} /></button></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="actions" style={{ justifyContent: 'space-between' }}>
              <button type="button" className="sm" onClick={() => setUnits((list) => [...list, { label: `Unit ${list.length + 1}`, gaj: '', price: '' }])}>
                <Icon name="plus" size={15} /> Add unit</button>
              <span className={`small ${over ? 'strong' : 'muted'}`} style={over ? { color: 'var(--danger)' } : undefined}>
                {totalGaj.toLocaleString('en-IN', { maximumFractionDigits: 2 })} of {plotGaj.toLocaleString('en-IN', { maximumFractionDigits: 2 })} gaj allocated
              </span>
            </div>
            {over && <Alert kind="warning">The units cover more land than the plot has.</Alert>}
            <Field label="Booking token (%)" type="number" min={0.5} max={100} step="0.5" value={form.tokenPercent}
              onChange={(e) => setForm({ ...form, tokenPercent: e.target.value })} />
          </>
        )}
        <ErrorAlert error={action.error} />
        <button type="submit" className="primary" disabled={action.busy || !form.title.trim()
          || (mode === 'WHOLE' ? !(Number(form.price) > 0) : !sharedValid)}>Create draft listing</button>
      </form>
    </Card>
  );
}
