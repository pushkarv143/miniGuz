import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { Icon, type IconName } from '../components/Icon';
import { Avatar } from '../components/ui';
import { humanize } from '../lib/format';

/** One sidebar entry; shown when the user holds any of `anyOf` (or always, when omitted). */
export interface MenuItem {
  label: string;
  to: string;
  icon: IconName;
  anyOf?: string[];
}

export interface MenuSection {
  title: string;
  items: MenuItem[];
}

/**
 * The office menu follows the life of a plot: land comes in (intake, verification,
 * listing), is sold (leads, bookings), money moves (collections, refunds, commissions)
 * and is looked after (care, resale). Visibility follows permissions; the API enforces them again.
 */
export const ADMIN_MENU: MenuSection[] = [
  {
    title: 'Overview',
    items: [
      { label: 'Dashboard', to: '/admin/dashboard', icon: 'dashboard' },
      { label: 'Reports', to: '/admin/reports', icon: 'chart', anyOf: ['REPORT_VIEW'] },
    ],
  },
  {
    title: 'Land intake',
    items: [
      { label: 'Customers', to: '/admin/customers', icon: 'users', anyOf: ['CUSTOMER_VIEW', 'CUSTOMER_CREATE'] },
      { label: 'Plots', to: '/admin/plots', icon: 'plot', anyOf: ['PROPERTY_CREATE', 'PROPERTY_UPDATE'] },
      { label: 'Verification desk', to: '/admin/verification', icon: 'shield', anyOf: ['PROPERTY_APPROVE'] },
      { label: 'Listings', to: '/admin/listings', icon: 'tag', anyOf: ['PROPERTY_APPROVE'] },
    ],
  },
  {
    title: 'Sales',
    items: [
      { label: 'Leads', to: '/admin/leads', icon: 'phone', anyOf: ['LEAD_VIEW'] },
      { label: 'Bookings', to: '/admin/bookings', icon: 'receipt', anyOf: ['BOOKING_VIEW'] },
      { label: 'Agents', to: '/admin/agents', icon: 'handshake', anyOf: ['AGENT_VIEW'] },
    ],
  },
  {
    title: 'Money',
    items: [
      { label: 'Payments', to: '/admin/payments', icon: 'wallet', anyOf: ['PAYMENT_VIEW'] },
      { label: 'Refunds', to: '/admin/refunds', icon: 'refresh', anyOf: ['PAYMENT_REFUND'] },
      { label: 'Commissions', to: '/admin/commissions', icon: 'rupee', anyOf: ['COMMISSION_VIEW'] },
      { label: 'Ledger', to: '/admin/ledger', icon: 'audit', anyOf: ['REPORT_VIEW'] },
    ],
  },
  {
    title: 'After sale',
    items: [
      { label: 'Property care', to: '/admin/care', icon: 'leaf', anyOf: ['CARE_VIEW'] },
      { label: 'Resale & valuation', to: '/admin/resale', icon: 'trend', anyOf: ['PORTFOLIO_VALUE'] },
      { label: 'Rewards', to: '/admin/rewards', icon: 'gift', anyOf: ['REWARD_MANAGE'] },
    ],
  },
  {
    title: 'Administration',
    items: [
      { label: 'User Management', to: '/admin/users', icon: 'user', anyOf: ['USER_VIEW'] },
      { label: 'Roles', to: '/admin/roles', icon: 'key', anyOf: ['ROLE_VIEW'] },
      { label: 'Permissions', to: '/admin/permissions', icon: 'lock', anyOf: ['PERMISSION_VIEW'] },
      { label: 'Sessions', to: '/admin/sessions', icon: 'eye', anyOf: ['USER_SESSION_VIEW'] },
      { label: 'Audit Logs', to: '/admin/audit-logs', icon: 'clipboard', anyOf: ['AUDIT_LOG_VIEW'] },
      { label: 'Settings', to: '/admin/settings', icon: 'settings', anyOf: ['SETTINGS_VIEW', 'SETTINGS_UPDATE'] },
    ],
  },
];

export function AdminLayout() {
  const { user, logout, hasAnyPermission } = useAuth();
  const navigate = useNavigate();
  const name = `${user?.firstName ?? ''} ${user?.lastName ?? ''}`.trim();

  return (
    <div className="app admin">
      <aside className="sidebar" aria-label="Office navigation">
        <Link to="/admin/dashboard" className="brand">
          <span className="logo-mark"><Icon name="plot" size={18} strokeWidth={2.2} /></span>
          <span>MiniGaj Office<small>Operations console</small></span>
        </Link>
        {ADMIN_MENU.map((section) => {
          const visible = section.items.filter((item) => !item.anyOf || hasAnyPermission(item.anyOf));
          if (visible.length === 0) return null;
          return (
            <nav key={section.title} aria-label={section.title}>
              <h2>{section.title}</h2>
              {visible.map((item) => (
                <NavLink key={item.to} to={item.to}><Icon name={item.icon} size={17} />{item.label}</NavLink>
              ))}
            </nav>
          );
        })}
        <div className="sidebar-foot">
          <Link to="/" style={{ color: 'inherit', padding: 0 }}><Icon name="external" size={14} /> Open public website</Link>
        </div>
      </aside>
      <div className="admin-main">
        <header className="topbar">
          <div className="role-chips">
            {user?.roles.map((r) => <span key={r} className="chip">{humanize(r)}</span>)}
          </div>
          <div className="user-menu">
            <NavLink to="/admin/account"><Avatar name={name} /> <span>{name}</span></NavLink>
            <button className="ghost sm" onClick={async () => { await logout(); navigate('/admin/login'); }}>
              <Icon name="logout" size={16} /> Logout
            </button>
          </div>
        </header>
        <main className="content"><Outlet /></main>
      </div>
    </div>
  );
}
