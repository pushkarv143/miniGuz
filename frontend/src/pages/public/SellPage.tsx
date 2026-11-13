import { Link } from 'react-router-dom';
import { useAuth } from '../../auth/AuthContext';
import { Icon, type IconName } from '../../components/Icon';

const SELL_STEPS: { icon: IconName; title: string; text: string }[] = [
  { icon: 'plot', title: 'Register your plot', text: 'Area, location and khasra / survey number. Takes five minutes.' },
  { icon: 'upload', title: 'Upload documents', text: 'Sale deed, registry, ID and address proof. Stored encrypted.' },
  { icon: 'shield', title: 'We verify 32 points', text: 'Title chain, mutation, dues, disputes and a site visit by our team.' },
  { icon: 'tag', title: 'Listed for buyers', text: 'Sell the whole plot or split it into units with their own prices.' },
  { icon: 'receipt', title: 'Buyers book & pay', text: 'Tokens and balances are collected online or at our office.' },
  { icon: 'building', title: 'Registry', text: 'We coordinate the registry; the sale amount is settled to you.' },
];

const DOCUMENTS = ['Sale deed', 'Registry papers', 'Owner ID proof (Aadhaar / PAN)', 'Address proof',
  'Mutation certificate (if any)', 'Latest tax receipt (if any)'];

function PageHero({ eyebrow, title, text, children }: { eyebrow: string; title: string; text: string; children?: React.ReactNode }) {
  return (
    <section className="hero" style={{ paddingBottom: '4rem' }}>
      <div className="container">
        <span className="eyebrow">{eyebrow}</span>
        <h1>{title}</h1>
        <p className="lead">{text}</p>
        {children && <div className="actions">{children}</div>}
      </div>
    </section>
  );
}

export function SellPage() {
  const { user } = useAuth();
  const customer = user?.userType === 'CUSTOMER';
  return (
    <>
      <PageHero eyebrow="Free listing · No brokerage to list" title="Sell your land to verified, serious buyers."
        text="List your plot or farm land for free. Our team checks the papers, publishes the listing and handles bookings, payments and the registry with you.">
        {customer && <Link className="button accent lg" to="/my-plots">Register my plot</Link>}
        {!user && <>
          <Link className="button accent lg" to="/login">Start with my mobile number</Link>
        </>}
        {user?.userType === 'BACK_OFFICE' && <Link className="button accent lg" to="/admin/plots/new">Register a plot for a customer</Link>}
      </PageHero>

      <section className="band">
        <div className="container">
          <div className="band-title"><div><h2>How selling works</h2><p>Six steps from your papers to the registry.</p></div></div>
          <div className="feature-grid" style={{ gridTemplateColumns: 'repeat(auto-fill, minmax(240px, 1fr))' }}>
            {SELL_STEPS.map((s, i) => (
              <div key={s.title} className="feature">
                <span className="fi"><Icon name={s.icon} /></span>
                <h3>{i + 1}. {s.title}</h3>
                <p>{s.text}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className="band alt">
        <div className="container split">
          <div>
            <h2>Keep these documents ready</h2>
            <p className="muted">Clear photos or PDFs (up to 10 MB each) are enough to start. Originals are seen during the site visit.</p>
            <div className="check-badges">
              {DOCUMENTS.map((d) => <span key={d}><Icon name="file" size={16} /> {d}</span>)}
            </div>
          </div>
          <div className="card">
            <h3><Icon name="building" size={18} /> Visit or call our office</h3>
            <p className="muted">Not comfortable uploading? Bring your papers to a MiniGaj office — an agent registers the plot for you and you sign in later with an OTP.</p>
            <p style={{ margin: 0 }}><strong>1800-000-000</strong> <span className="muted">(toll free, 9 am – 7 pm)</span></p>
          </div>
        </div>
      </section>
    </>
  );
}

const PLANS = [
  { plan: 'BASIC', name: 'Basic', price: '₹3,000', visits: 'Visit every 3 months', points: ['Boundary and encroachment check', 'Geo-tagged photos', 'Report on email'] },
  { plan: 'STANDARD', name: 'Standard', price: '₹6,000', visits: 'Visit every month', points: ['Everything in Basic', 'SMS alert if something is wrong', 'Local inquiry by the inspector'], popular: true },
  { plan: 'PREMIUM', name: 'Premium', price: '₹12,000', visits: 'Visit every 15 days', points: ['Everything in Standard', 'Priority action on encroachment', 'Annual valuation update'] },
];

export function PropertyCareInfoPage() {
  const { user } = useAuth();
  const cta = user?.userType === 'CUSTOMER'
    ? <Link className="button primary wide" to="/care">Request care</Link>
    : <Link className="button primary wide" to="/login" state={{ from: '/care' }}>Login to request</Link>;
  return (
    <>
      <PageHero eyebrow="For land you own" title="Your land, looked after while you are away."
        text="An inspector visits your plot on schedule, checks the boundary and reports with photos. If anything is wrong, you hear about it the same day." />
      <section className="band">
        <div className="container">
          <div className="band-title"><div><h2>Choose a plan</h2><p>Yearly plans. Cancel any time before activation.</p></div></div>
          <div className="feature-grid" style={{ gridTemplateColumns: 'repeat(auto-fill, minmax(260px, 1fr))' }}>
            {PLANS.map((p) => (
              <div key={p.plan} className="price-card" style={p.popular ? { borderColor: 'var(--primary)', borderWidth: 2 } : undefined}>
                {p.popular && <span className="badge tone-green plain">Most chosen</span>}
                <h3 style={{ marginTop: '0.5rem' }}>{p.name}</h3>
                <div className="big">{p.price}<span className="muted small" style={{ fontWeight: 500 }}> / year</span></div>
                <p className="muted">{p.visits}</p>
                <ul className="plain-list">{p.points.map((pt) => <li key={pt}><Icon name="check" size={15} /> {pt}</li>)}</ul>
                {cta}
              </div>
            ))}
          </div>
        </div>
      </section>
    </>
  );
}
