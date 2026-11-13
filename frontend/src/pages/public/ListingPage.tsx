import { useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { bookingApi, listingApi, type Listing } from '../../api/business';
import { useAuth } from '../../auth/AuthContext';
import { Icon } from '../../components/Icon';
import { PlotArt } from '../../components/PlotArt';
import { Alert, EmptyState, ErrorAlert, Fact, Field, Spinner, StatusBadge, TextArea, toast } from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';
import { area, date, humanize, inr, inrShort, perGaj, place, priceRange } from '../../lib/format';

/** The mandatory checks every listed plot has passed (labels from the verification catalog). */
const MANDATORY_CHECKS = [
  'Original sale deed seen', 'Title is clear', 'Ownership chain (30 years) verified', "Seller's name in government land records",
  'Khasra / survey number verified', "Mutation completed in seller's name", 'Encumbrance certificate checked',
  'No loan / mortgage on the property', 'No legal disputes', 'Property tax cleared', 'Land use type confirmed',
  'Site visited', 'Boundaries match the documents', 'Road access available', 'No encroachment',
];

function Gallery({ listing: l }: { listing: Listing }) {
  const ids = l.mediaIds.slice(0, 3);
  if (ids.length === 0) {
    return <div className="gallery-grid single"><PlotArt seed={l.id} kind={l.plotType} label={l.title} /></div>;
  }
  return (
    <div className={`gallery-grid ${ids.length === 1 ? 'single' : ''}`}>
      {ids.map((m, i) => <img key={m} src={listingApi.mediaUrl(l.id, m)} alt={`${l.title} photo ${i + 1}`} loading={i ? 'lazy' : 'eager'} />)}
      {ids.length === 2 && <PlotArt seed={l.id} kind={l.plotType} />}
    </div>
  );
}

function MapEmbed({ lat, lng }: { lat: number; lng: number }) {
  const d = 0.02;
  const src = `https://www.openstreetmap.org/export/embed.html?bbox=${lng - d}%2C${lat - d * 0.75}%2C${lng + d}%2C${lat + d * 0.75}&layer=mapnik&marker=${lat}%2C${lng}`;
  return <iframe className="map-frame" title="Approximate location map" src={src} loading="lazy" />;
}

export function ListingPage() {
  const { id = '' } = useParams();
  const { data: l, error, loading } = useApiData(() => listingApi.get(id), [id]);
  if (loading) return <Spinner />;
  if (!l) {
    return (
      <div className="container" style={{ paddingTop: '2rem' }}>
        <ErrorAlert error={error} />
        <EmptyState icon="plot" title="This plot is no longer listed" action={<Link className="button primary" to="/plots">Browse plots</Link>}>
          It may have been sold or withdrawn by the owner.
        </EmptyState>
      </div>
    );
  }
  return <ListingView listing={l} />;
}

function ListingView({ listing: l }: { listing: Listing }) {
  const available = l.units.filter((u) => u.status === 'AVAILABLE');
  return (
    <div className="container" style={{ paddingTop: '1.25rem' }}>
      <div className="breadcrumb">
        <Link to="/">Home</Link><Icon name="chevronRight" size={12} />
        <Link to="/plots">Plots</Link><Icon name="chevronRight" size={12} />
        {l.district && <><Link to={`/plots?district=${encodeURIComponent(l.district)}`}>{l.district}</Link><Icon name="chevronRight" size={12} /></>}
        <span>{l.listingCode}</span>
      </div>
      <div className="page-header" style={{ marginBottom: 0 }}>
        <div>
          <h1>{l.title}</h1>
          <p className="listing-loc" style={{ fontSize: '0.95rem' }}><Icon name="pin" size={16} /> {place(l.village, l.district, l.state)}</p>
          <div className="chips" style={{ marginTop: '0.5rem' }}>
            <span className="verified-tag"><Icon name="shield" size={13} /> Verified on 32 points</span>
            <span className="chip">{humanize(l.plotType)}</span>
            <span className="chip">{l.saleMode === 'SHARED' ? `${l.unitsTotal} units` : 'Whole plot'}</span>
            {l.status === 'SOLD_OUT' && <StatusBadge status="SOLD_OUT" label="Sold out" />}
          </div>
        </div>
        <div className="right">
          <div className="listing-price" style={{ fontSize: '1.8rem' }}>{priceRange(l.priceFrom, l.priceTo)}</div>
          <span className="muted">{available.length} of {l.unitsTotal} available</span>
        </div>
      </div>

      <Gallery listing={l} />

      <div className="split wide-side">
        <div>
          <section className="card">
            <h2>Key facts</h2>
            <div className="fact-grid">
              <Fact label="Plot area">{area(l.areaSqM)}</Fact>
              <Fact label="In square feet">{area(l.areaSqM, 'SQ_FT')}</Fact>
              <Fact label="In square metres">{area(l.areaSqM, 'SQ_METER')}</Fact>
              <Fact label="Land use">{humanize(l.plotType)}</Fact>
              <Fact label="Sold as">{l.saleMode === 'SHARED' ? 'Separate units' : 'Whole plot'}</Fact>
              <Fact label="Booking token">{l.tokenPercent}% of price</Fact>
              <Fact label="Listed on">{date(l.publishedAt)}</Fact>
              <Fact label="Listing code">{l.listingCode}</Fact>
            </div>
          </section>

          {l.description && (
            <section className="card">
              <h2>About this plot</h2>
              <p style={{ whiteSpace: 'pre-line', marginBottom: 0 }}>{l.description}</p>
            </section>
          )}

          <section className="card">
            <h2>{l.saleMode === 'SHARED' ? 'Units and prices' : 'Price'}</h2>
            <div className="table-wrap">
              <table>
                <thead><tr><th>Unit</th><th>Area</th><th className="right">Price</th><th className="right">Rate</th><th>Status</th></tr></thead>
                <tbody>
                  {l.units.map((u) => (
                    <tr key={u.id}>
                      <td><strong>{u.label}</strong></td>
                      <td>{area(u.areaSqM)} <span className="sub">{area(u.areaSqM, 'SQ_FT')}</span></td>
                      <td className="right num">{inr(u.price)}</td>
                      <td className="right num muted">{perGaj(u.price, u.areaSqM)}</td>
                      <td><StatusBadge status={u.status} label={humanize(u.status)} /></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>

          <section className="card">
            <h2><Icon name="shield" size={18} /> 32-point verification passed</h2>
            <p className="muted">Our legal and field team checked the papers and visited the land. Highlights:</p>
            <div className="check-badges">
              {MANDATORY_CHECKS.map((c) => <span key={c}><Icon name="checkCircle" size={16} /> {c}</span>)}
            </div>
          </section>

          {l.approxLatitude != null && l.approxLongitude != null && (
            <section className="card">
              <h2>Approximate location</h2>
              <p className="muted">Shown within about a kilometre. The exact location is shared once you book.</p>
              <MapEmbed lat={l.approxLatitude} lng={l.approxLongitude} />
            </section>
          )}
        </div>

        <aside className="sticky">
          <ActionsCard listing={l} />
        </aside>
      </div>
    </div>
  );
}

function ActionsCard({ listing: l }: { listing: Listing }) {
  const { user, hasPermission } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [agentCode, setAgentCode] = useState('');
  const [message, setMessage] = useState('');
  const [saved, setSaved] = useState(false);
  const booking = useAction();
  const enquiry = useAction();
  const fav = useAction();
  const available = l.units.filter((u) => u.status === 'AVAILABLE');
  const cheapest = available.length ? Math.min(...available.map((u) => u.price)) : null;
  const toLogin = () => navigate('/login', { state: { from: location.pathname } });

  async function ask(event: FormEvent) {
    event.preventDefault();
    if (await enquiry.run(() => listingApi.ask(l.id, message.trim()))) {
      setMessage('');
      toast('Question sent. The agent will call you soon.');
    }
  }

  return (
    <div className="stack">
      <div className="price-card">
        <span className="muted small">{available.length > 1 ? 'Starting from' : 'Price'}</span>
        <div className="big">{cheapest != null ? inrShort(cheapest) : priceRange(l.priceFrom, l.priceTo)}</div>
        {cheapest != null && <p className="muted small">Reserve with a token of {l.tokenPercent}% ({inr(Math.round(cheapest * l.tokenPercent / 100))} on the cheapest unit). The unit is held for you for 15 minutes while you pay.</p>}

        {!user && (
          <div className="stack" style={{ gap: '0.5rem' }}>
            <button className="primary lg" disabled={available.length === 0} onClick={toLogin}>Login to book</button>
            <button className="lg" onClick={toLogin}>Login to enquire</button>
          </div>
        )}

        {user?.userType === 'BACK_OFFICE' && (
          <Alert kind="info">
            You are signed in as staff. <Link to={`/admin/bookings/new?listing=${l.id}`}>Book for a customer</Link>
          </Alert>
        )}

        {user?.userType === 'CUSTOMER' && hasPermission('BOOKING_CREATE') && available.length > 0 && (
          <>
            <Field label="Agent code (optional)" placeholder="AG001001" value={agentCode}
              onChange={(e) => setAgentCode(e.target.value.toUpperCase())} hint="If an agent helped you, credit them." />
            <div className="unit-list">
              {l.units.map((u) => (
                <div key={u.id} className={`unit ${u.status !== 'AVAILABLE' ? 'taken' : ''}`}>
                  <span><strong>{u.label}</strong><span className="muted small">{area(u.areaSqM)} · {inrShort(u.price)}</span></span>
                  {u.status === 'AVAILABLE'
                    ? <button className="primary sm" disabled={booking.busy} onClick={async () => {
                      const b = await booking.run(() => bookingApi.book(l.id, u.id, agentCode));
                      if (b) navigate(`/bookings/${b.id}`);
                    }}>Book</button>
                    : <StatusBadge status={u.status} label={humanize(u.status)} />}
                </div>
              ))}
            </div>
            <ErrorAlert error={booking.error} />
          </>
        )}
        {user?.userType === 'CUSTOMER' && available.length === 0 && <Alert kind="warning">All units are booked. Save it — units free up when reservations lapse.</Alert>}

        {user?.userType === 'CUSTOMER' && hasPermission('PROPERTY_FAVORITE') && (
          <button className="wide" style={{ marginTop: '0.75rem' }} disabled={fav.busy} onClick={async () => {
            const next = !saved;
            if ((await fav.run(() => listingApi.favorite(l.id, next))) !== undefined) {
              setSaved(next);
              toast(next ? 'Saved to your shortlist' : 'Removed from your shortlist');
            }
          }}>
            <Icon name="heart" size={16} /> {saved ? 'Saved' : 'Save to shortlist'}
          </button>
        )}
      </div>

      {user?.userType === 'CUSTOMER' && hasPermission('PROPERTY_INQUIRY_CREATE') && (
        <form className="card" onSubmit={ask}>
          <h3>Ask about this plot</h3>
          <TextArea label="Your question" required maxLength={2000} value={message} placeholder="Can I visit this Sunday? Is the road pucca?"
            onChange={(e) => setMessage(e.target.value)} />
          <ErrorAlert error={enquiry.error} />
          <button type="submit" className="primary wide" disabled={enquiry.busy || !message.trim()}>Send question</button>
        </form>
      )}

      <div className="card soft small">
        <strong><Icon name="phone" size={15} /> Prefer to talk?</strong>
        <p className="muted" style={{ margin: '0.3rem 0 0' }}>Call 1800-000-000 (toll free) or visit our office with the code {l.listingCode}.</p>
      </div>
    </div>
  );
}
