import { useMemo, useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { listingApi } from '../../api/business';
import { Icon, type IconName } from '../../components/Icon';
import { ListingCard, ListingCardSkeleton } from '../../components/ListingCard';
import { EmptyState, ErrorAlert } from '../../components/ui';
import { useApiData } from '../../hooks/useApiData';
import { convertArea } from '../../lib/format';

const TYPES = [
  { value: '', label: 'All plots' },
  { value: 'RESIDENTIAL', label: 'Residential' },
  { value: 'AGRICULTURAL', label: 'Agricultural' },
  { value: 'COMMERCIAL', label: 'Commercial' },
  { value: 'INDUSTRIAL', label: 'Industrial' },
];

export const BUDGETS = [
  { value: '', label: 'Any budget' },
  { value: '1000000', label: 'Up to ₹10 L' },
  { value: '2500000', label: 'Up to ₹25 L' },
  { value: '5000000', label: 'Up to ₹50 L' },
  { value: '10000000', label: 'Up to ₹1 Cr' },
  { value: '25000000', label: 'Up to ₹2.5 Cr' },
];

/** Minimum plot size presets, entered in gaj and sent in square metres. */
export const AREAS = [
  { value: '', label: 'Any size' },
  { value: '100', label: '100+ gaj' },
  { value: '200', label: '200+ gaj' },
  { value: '500', label: '500+ gaj' },
  { value: '1000', label: '1,000+ gaj' },
  { value: '4840', label: '1 acre+' },
];
export const gajToSqM = (gaj: string) => (gaj ? String(Math.round(Number(gaj) / convertArea(1, 'GAJ'))) : '');

const CATEGORIES: { type: string; title: string; text: string; icon: IconName }[] = [
  { type: 'RESIDENTIAL', title: 'Residential plots', text: 'Build your home in approved colonies', icon: 'home' },
  { type: 'AGRICULTURAL', title: 'Agricultural land', text: 'Farm land with clear title and road access', icon: 'leaf' },
  { type: 'COMMERCIAL', title: 'Commercial plots', text: 'Shops, offices and highway frontage', icon: 'building' },
  { type: 'INDUSTRIAL', title: 'Industrial land', text: 'Sheds, warehouses and RIICO areas', icon: 'settings' },
];

const FEATURES: { icon: IconName; title: string; text: string }[] = [
  { icon: 'shield', title: '32-point verification', text: 'Title chain, mutation, encumbrance, court cases and a site visit before any plot goes live.' },
  { icon: 'lock', title: 'Documents stay private', text: 'Aadhaar and PAN are encrypted; only the verification team ever sees them.' },
  { icon: 'receipt', title: 'Pay a small token', text: 'Reserve a plot with a token online or at our office; the balance follows at your pace.' },
  { icon: 'leaf', title: 'Care after you buy', text: 'Regular site visits with photos so nobody encroaches on your land.' },
];

const FALLBACK_DISTRICTS = ['Jaipur', 'Ajmer', 'Alwar', 'Jodhpur', 'Udaipur', 'Kota', 'Sikar', 'Bhilwara'];

export function HomePage() {
  const navigate = useNavigate();
  const [type, setType] = useState('');
  const [q, setQ] = useState('');
  const [budget, setBudget] = useState('');
  const [size, setSize] = useState('');
  const fresh = useApiData(() => listingApi.search({ sort: 'newest', size: 8 }), []);

  const districts = useMemo(() => {
    const found = [...new Set((fresh.data?.content ?? []).map((l) => l.district).filter((d): d is string => !!d))];
    return found.length >= 4 ? found : [...new Set([...found, ...FALLBACK_DISTRICTS])].slice(0, 10);
  }, [fresh.data]);

  function search(event: FormEvent) {
    event.preventDefault();
    const params = new URLSearchParams();
    if (q.trim()) params.set('q', q.trim());
    if (type) params.set('plotType', type);
    if (budget) params.set('maxPrice', budget);
    if (size) params.set('minAreaSqM', gajToSqM(size));
    navigate(`/plots?${params}`);
  }

  return (
    <>
      <section className="hero">
        <div className="container">
          <span className="eyebrow"><Icon name="shield" size={14} /> Every plot legally verified before listing</span>
          <h1>Buy verified plots and land, without the paperwork worry.</h1>
          <p className="lead">Residential plots, farm land and commercial land from owners across India — checked
            by our legal team on 32 points, with registry support until the land is in your name.</p>
          <form className="search-panel" onSubmit={search} role="search">
            <div className="search-tabs" role="tablist" aria-label="Plot type">
              {TYPES.map((t) => (
                <button key={t.value} type="button" role="tab" aria-selected={type === t.value}
                  className={type === t.value ? 'active' : ''} onClick={() => setType(t.value)}>{t.label}</button>
              ))}
            </div>
            <div className="search-bar">
              <label>
                <span>Location</span>
                <input placeholder="Village, district or colony name" value={q} onChange={(e) => setQ(e.target.value)} />
              </label>
              <label>
                <span>Budget</span>
                <select value={budget} onChange={(e) => setBudget(e.target.value)}>
                  {BUDGETS.map((b) => <option key={b.value} value={b.value}>{b.label}</option>)}
                </select>
              </label>
              <label>
                <span>Plot size</span>
                <select value={size} onChange={(e) => setSize(e.target.value)}>
                  {AREAS.map((a) => <option key={a.value} value={a.value}>{a.label}</option>)}
                </select>
              </label>
              <button type="submit" className="accent"><Icon name="search" /> Search</button>
            </div>
          </form>
          <div className="trust-row">
            <span><Icon name="checkCircle" /> 32-point verified</span>
            <span><Icon name="building" /> Registry support</span>
            <span><Icon name="lock" /> Safe token payments</span>
            <span><Icon name="phone" /> Help in Hindi & English</span>
          </div>
        </div>
      </section>

      <section className="band">
        <div className="container">
          <div className="band-title"><div><h2>What are you looking for?</h2><p>Browse by the kind of land you need.</p></div></div>
          <div className="category-grid">
            {CATEGORIES.map((c) => (
              <Link key={c.type} className="category-card" to={`/plots?plotType=${c.type}`}>
                <span className="ci"><Icon name={c.icon} size={22} /></span>
                <span><strong>{c.title}</strong><span>{c.text}</span></span>
              </Link>
            ))}
          </div>
        </div>
      </section>

      <section className="band alt">
        <div className="container">
          <div className="band-title">
            <div><h2>Fresh verified listings</h2><p>Newly approved by our verification desk.</p></div>
            <Link className="button" to="/plots">See all plots <Icon name="arrowRight" size={16} /></Link>
          </div>
          <ErrorAlert error={fresh.error} />
          <div className="listing-grid">
            {fresh.loading && [0, 1, 2, 3].map((i) => <ListingCardSkeleton key={i} />)}
            {fresh.data?.content.map((l) => <ListingCard key={l.id} listing={l} />)}
          </div>
          {fresh.data?.content.length === 0 && (
            <EmptyState icon="plot" title="New plots are being verified"
              action={<Link className="button primary" to="/sell">List your land</Link>}>
              Our team is checking the latest plots. Own land? List it today — it is free.
            </EmptyState>
          )}
        </div>
      </section>

      <section className="band">
        <div className="container">
          <div className="band-title"><div><h2>Why buyers choose MiniGaj</h2><p>Land is the biggest purchase most families make. We make it safe.</p></div></div>
          <div className="feature-grid">
            {FEATURES.map((f) => (
              <div key={f.title} className="feature">
                <span className="fi"><Icon name={f.icon} /></span>
                <h3>{f.title}</h3>
                <p>{f.text}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className="band alt">
        <div className="container">
          <div className="band-title"><div><h2>How buying works</h2><p>From the first search to the registry, in four steps.</p></div></div>
          <div className="how">
            <div><strong>Search</strong><span>Filter verified plots by district, budget and size.</span></div>
            <div><strong>Visit & ask</strong><span>Send a question; the agent arranges a site visit.</span></div>
            <div><strong>Pay the token</strong><span>Reserve the unit online or at our office; it is held for you.</span></div>
            <div><strong>Registry & care</strong><span>Pay the balance, we help with the registry and look after the land.</span></div>
          </div>
        </div>
      </section>

      <section className="band">
        <div className="container">
          <div className="band-title"><div><h2>Popular districts</h2><p>Where buyers are looking right now.</p></div></div>
          <div className="district-chips">
            {districts.map((d) => <Link key={d} to={`/plots?district=${encodeURIComponent(d)}`}><Icon name="pin" size={14} /> {d}</Link>)}
          </div>
        </div>
      </section>

      <section className="container stack" style={{ gap: '1rem' }}>
        <div className="cta-band">
          <div><h2>Own land? Sell it to verified buyers.</h2><p>List for free. Our team verifies the papers and handles bookings and payments.</p></div>
          <Link className="button accent lg" to="/sell">Post property FREE</Link>
        </div>
        <div className="cta-band" style={{ background: 'linear-gradient(120deg, #13201b, #3c4a45)' }}>
          <div><h2>Are you a MiniGaj agent?</h2><p>Register plots for your customers, book units and track your commission.</p></div>
          <Link className="button lg" to="/admin/login">Agent login</Link>
        </div>
      </section>
    </>
  );
}
