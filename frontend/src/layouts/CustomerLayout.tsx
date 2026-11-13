import { NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { RequiredConsentsBanner } from '../components/account/CustomerProfileSections';
import { Icon, type IconName } from '../components/Icon';
import { Avatar } from '../components/ui';
import { SiteFooter, SiteHeader } from './PublicLayout';

interface NavItem { to: string; label: string; icon: IconName; permission?: string }

const BUYING: NavItem[] = [
  { to: '/dashboard', label: 'Dashboard', icon: 'dashboard' },
  { to: '/favorites', label: 'Saved plots', icon: 'heart', permission: 'PROPERTY_FAVORITE' },
  { to: '/enquiries', label: 'My enquiries', icon: 'phone', permission: 'PROPERTY_INQUIRY_VIEW_OWN' },
  { to: '/bookings', label: 'My bookings', icon: 'receipt', permission: 'BOOKING_VIEW' },
];
const OWNING: NavItem[] = [
  { to: '/portfolio', label: 'Portfolio', icon: 'trend' },
  { to: '/my-plots', label: 'Sell my land', icon: 'plot', permission: 'PROPERTY_CREATE' },
  { to: '/care', label: 'Property care', icon: 'leaf', permission: 'CARE_VIEW' },
  { to: '/rewards', label: 'Rewards', icon: 'gift' },
];
const ACCOUNT: NavItem[] = [
  { to: '/profile', label: 'Profile', icon: 'user' },
  { to: '/settings', label: 'Security', icon: 'lock' },
];

export function CustomerLayout() {
  const { user, logout, hasPermission } = useAuth();
  const navigate = useNavigate();
  const items = (list: NavItem[]) => list.filter((i) => !i.permission || hasPermission(i.permission))
    .map((i) => <NavLink key={i.to} to={i.to}><Icon name={i.icon} size={17} />{i.label}</NavLink>);
  const name = `${user?.firstName ?? ''} ${user?.lastName ?? ''}`.trim();

  return (
    <div className="site app customer">
      <SiteHeader />
      <div className="container site-main">
        <div className="account-layout">
          <nav className="account-nav" aria-label="My account">
            <div className="who">
              <Avatar name={name} />
              <div><strong>{name}</strong><span className="muted small">{user?.email ?? user?.phone}</span></div>
            </div>
            <NavLink to="/plots"><Icon name="search" size={17} />Find plots</NavLink>
            <h4>Buying</h4>
            {items(BUYING)}
            <h4>Owning</h4>
            {items(OWNING)}
            <h4>Account</h4>
            {items(ACCOUNT)}
            <button type="button" className="ghost wide" style={{ justifyContent: 'flex-start', marginTop: '0.5rem' }}
              onClick={async () => { await logout(); navigate('/login'); }}>
              <Icon name="logout" size={17} /> Logout
            </button>
          </nav>
          <main className="content"><RequiredConsentsBanner /><Outlet /></main>
        </div>
      </div>
      <SiteFooter />
    </div>
  );
}
