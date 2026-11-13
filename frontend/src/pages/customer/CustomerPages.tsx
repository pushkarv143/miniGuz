import { Link } from 'react-router-dom';
import { bookingApi, listingApi, portfolioApi } from '../../api/business';
import { useAuth } from '../../auth/AuthContext';
import { ChangePasswordForm, MySessions, ProfileForm } from '../../components/account/AccountSections';
import {
  AddressesSection, CommunicationPreferences, PersonalDetailsForm, PhoneVerification,
} from '../../components/account/CustomerProfileSections';
import { Icon } from '../../components/Icon';
import { Card, EmptyState, PageHeader, Stat, StatusBadge } from '../../components/ui';
import { useApiData } from '../../hooks/useApiData';
import { date, inr, inrShort } from '../../lib/format';


export function CustomerDashboardPage() {
  const { user, hasPermission } = useAuth();
  const bookings = useApiData(() => (hasPermission('BOOKING_VIEW') ? bookingApi.list() : Promise.resolve(null)), []);
  const saved = useApiData(() => (hasPermission('PROPERTY_FAVORITE') ? listingApi.favorites() : Promise.resolve(null)), []);
  const enquiries = useApiData(() => (hasPermission('PROPERTY_INQUIRY_VIEW_OWN') ? listingApi.myInquiries() : Promise.resolve(null)), []);
  const portfolio = useApiData(() => portfolioApi.mine().catch(() => null), []);
  const open = bookings.data?.content.filter((b) => ['HELD', 'BOOKED', 'PAID'].includes(b.status)) ?? [];
  const held = open.filter((b) => b.status === 'HELD');

  return (
    <section>
      <PageHeader title={`Namaste, ${user?.firstName ?? ''}`} subtitle="Your plots, bookings and saved searches in one place."
        actions={<Link className="button primary" to="/plots"><Icon name="search" size={16} /> Find plots</Link>} />

      {held.map((b) => (
        <div key={b.id} className="alert alert-warning" role="status">
          <Icon name="clock" />
          <div><strong>{b.unitLabel} of {b.listingTitle} is reserved for you.</strong> Pay the token of {inr(b.tokenAmount)} to confirm it.
            {' '}<Link to={`/bookings/${b.id}`}>Pay now</Link></div>
        </div>
      ))}

      <div className="stat-grid">
        <Stat icon="receipt" label="Active bookings" value={bookings.data ? open.length : '—'} to="/bookings" />
        <Stat icon="heart" label="Saved plots" value={saved.data?.length ?? '—'} to="/favorites" />
        <Stat icon="phone" label="Enquiries" value={enquiries.data?.totalElements ?? '—'} to="/enquiries" />
        <Stat icon="trend" label="Portfolio value" value={portfolio.data ? inrShort(portfolio.data.currentValue) : '—'}
          hint={portfolio.data && portfolio.data.holdings > 0 ? `${portfolio.data.gainPercent}% gain` : undefined} to="/portfolio" />
      </div>

      <div className="split">
        <Card title="Recent bookings" actions={<Link to="/bookings">View all</Link>}>
          {bookings.data && bookings.data.content.length === 0 && (
            <EmptyState icon="receipt" title="No bookings yet" action={<Link className="button primary" to="/plots">Browse verified plots</Link>}>
              Reserve a plot with a small token; it is held for you while you pay.
            </EmptyState>
          )}
          <div className="stack" style={{ gap: '0.5rem' }}>
            {bookings.data?.content.slice(0, 5).map((b) => (
              <Link key={b.id} to={`/bookings/${b.id}`} className="doc-tile" style={{ color: 'inherit' }}>
                <span className="doc-icon"><Icon name="receipt" /></span>
                <span className="doc-body"><strong>{b.listingTitle} · {b.unitLabel}</strong>
                  <span className="muted small">{b.bookingNo} · {inr(b.unitPrice)} · booked {date(b.createdAt)}</span></span>
                <StatusBadge status={b.status} />
              </Link>
            ))}
          </div>
        </Card>
        <Card title="Quick actions">
          <div className="stack" style={{ gap: '0.5rem' }}>
            <Link className="button wide" to="/plots"><Icon name="search" size={16} /> Search plots</Link>
            {hasPermission('PROPERTY_CREATE') && <Link className="button wide" to="/my-plots"><Icon name="plot" size={16} /> Sell my land</Link>}
            {hasPermission('CARE_VIEW') && <Link className="button wide" to="/care"><Icon name="leaf" size={16} /> Property care</Link>}
            <Link className="button wide" to="/rewards"><Icon name="gift" size={16} /> Refer a friend</Link>
            <Link className="button wide" to="/profile"><Icon name="user" size={16} /> Complete my profile</Link>
          </div>
        </Card>
      </div>
    </section>
  );
}

export function ProfilePage() {
  return (
    <section>
      <PageHeader title="My profile" subtitle="Your details help us suggest the right plots and prepare the registry papers." />
      <ProfileForm />
      <PhoneVerification />
      <PersonalDetailsForm />
      <AddressesSection />
      <CommunicationPreferences />
    </section>
  );
}

export function CustomerSettingsPage() {
  return (
    <section>
      <PageHeader title="Settings" subtitle="Password and the devices signed in to your account." />
      <ChangePasswordForm />
      <MySessions />
    </section>
  );
}
