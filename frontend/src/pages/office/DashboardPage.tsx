import { Link } from 'react-router-dom';
import {
  agentApi, bookingApi, careApi, financeApi, listingApi, plotApi, portfolioApi, type BookingStatus,
} from '../../api/business';
import { adminApi } from '../../api/endpoints';
import type { UserQuery } from '../../api/endpoints';
import { useAuth } from '../../auth/AuthContext';
import { Can } from '../../auth/Can';
import { Icon, type IconName } from '../../components/Icon';
import { Card, EmptyState, ErrorAlert, Spinner, Stat, StatusBadge } from '../../components/ui';
import { useApiData } from '../../hooks/useApiData';
import { useNames } from '../../hooks/useNames';
import { dateTime, inr, inrShort } from '../../lib/format';
import { greeting } from './salesShared';
import './sales.css';

interface WorkTile { key: string; permission: string; label: string; hint: string; icon: IconName; to: string; count: () => Promise<number> }

/** What is waiting for someone in the office. Each tile needs the permission its API needs. */
const WORK: WorkTile[] = [
  { key: 'verify', permission: 'PROPERTY_APPROVE', label: 'Plots to verify', hint: 'KYC submitted, waiting for review',
    icon: 'shield', to: '/admin/verification', count: () => plotApi.reviewQueue().then((p) => p.totalElements) },
  { key: 'leads', permission: 'LEAD_VIEW', label: 'New leads', hint: 'Not contacted yet', icon: 'phone',
    to: '/admin/leads', count: () => listingApi.leads('NEW').then((p) => p.totalElements) },
  { key: 'held', permission: 'BOOKING_VIEW', label: 'Awaiting token', hint: 'Units on a 15-minute hold', icon: 'clock',
    to: '/admin/bookings?status=HELD', count: () => bookingApi.list('HELD').then((p) => p.totalElements) },
  { key: 'booked', permission: 'BOOKING_VIEW', label: 'Balance due', hint: 'Token paid, balance pending', icon: 'wallet',
    to: '/admin/bookings?status=BOOKED', count: () => bookingApi.list('BOOKED').then((p) => p.totalElements) },
  { key: 'paid', permission: 'BOOKING_VIEW', label: 'Ready for registry', hint: 'Fully paid', icon: 'doc',
    to: '/admin/bookings?status=PAID', count: () => bookingApi.list('PAID').then((p) => p.totalElements) },
  { key: 'refunds', permission: 'PAYMENT_REFUND', label: 'Refunds to approve', hint: 'From cancelled bookings', icon: 'refresh',
    to: '/admin/refunds', count: () => financeApi.pendingRefunds().then((r) => r.length) },
  { key: 'comm-approve', permission: 'COMMISSION_APPROVE', label: 'Commissions to approve', hint: 'Accrued on registered sales',
    icon: 'rupee', to: '/admin/commissions?status=ACCRUED', count: () => financeApi.commissions('ACCRUED').then((p) => p.totalElements) },
  { key: 'comm-pay', permission: 'COMMISSION_PAY', label: 'Commissions to pay', hint: 'Approved, payout pending',
    icon: 'wallet', to: '/admin/commissions?status=APPROVED', count: () => financeApi.commissions('APPROVED').then((p) => p.totalElements) },
  { key: 'care', permission: 'CARE_VIEW', label: 'Care visits overdue', hint: 'Inspection date passed', icon: 'leaf',
    to: '/admin/care?tab=OVERDUE', count: () => careApi.list({ overdue: true }).then((p) => p.totalElements) },
  { key: 'agents', permission: 'AGENT_APPROVE', label: 'Agents to approve', hint: 'Recruited, waiting for approval',
    icon: 'handshake', to: '/admin/agents?status=PENDING_APPROVAL',
    count: () => agentApi.list({ status: 'PENDING_APPROVAL' }).then((p) => p.totalElements) },
  { key: 'resale', permission: 'PORTFOLIO_VALUE', label: 'Resale requests', hint: 'Owners who want to sell', icon: 'trend',
    to: '/admin/resale', count: () => portfolioApi.resaleRequests().then((r) => r.length) },
];

const QUICK: { label: string; to: string; icon: IconName; permission: string }[] = [
  { label: 'Onboard customer', to: '/admin/customers', icon: 'users', permission: 'CUSTOMER_CREATE' },
  { label: 'Register plot', to: '/admin/plots/new', icon: 'plot', permission: 'PROPERTY_CREATE' },
  { label: 'Book for customer', to: '/admin/bookings/new', icon: 'receipt', permission: 'BOOKING_CREATE' },
  { label: 'Log a lead', to: '/admin/leads?new=1', icon: 'phone', permission: 'LEAD_CREATE' },
  { label: 'Record payment', to: '/admin/bookings?status=BOOKED', icon: 'counter', permission: 'PAYMENT_CREATE' },
];

const PIPELINE: { status: BookingStatus; label: string }[] = [
  { status: 'HELD', label: 'On hold' }, { status: 'BOOKED', label: 'Token paid' },
  { status: 'PAID', label: 'Fully paid' }, { status: 'REGISTERED', label: 'Registered' },
];

function TodaysWork() {
  const { hasPermission, user } = useAuth();
  const tiles = WORK.filter((t) => hasPermission(t.permission));
  const { data, loading } = useApiData(() => Promise.allSettled(tiles.map((t) => t.count())),
    [user?.id, tiles.map((t) => t.key).join()]);
  if (tiles.length === 0) {
    return <EmptyState icon="checkCircle" title="Nothing assigned to your role yet">Ask an administrator for the permissions your job needs.</EmptyState>;
  }
  return (
    <div className="stat-grid">
      {tiles.map((t, i) => {
        const result = data?.[i];
        const value = loading ? '…' : result?.status === 'fulfilled' ? result.value : '—';
        return (
          <Stat key={t.key} label={t.label} hint={t.hint} icon={t.icon} to={t.to} value={value}
            attention={result?.status === 'fulfilled' && result.value > 0} />
        );
      })}
    </div>
  );
}

function SalesPipeline() {
  const { data } = useApiData(() => Promise.allSettled(PIPELINE.map((s) => bookingApi.list(s.status))), []);
  return (
    <Card title="Sales pipeline" actions={<Link to="/admin/bookings" className="button sm ghost">All bookings <Icon name="arrowRight" size={14} /></Link>}>
      <div className="pipeline">
        {PIPELINE.map((s, i) => {
          const r = data?.[i];
          const page = r?.status === 'fulfilled' ? r.value : null;
          const amount = page?.content.reduce((sum, b) => sum + Number(b.unitPrice), 0);
          return (
            <Link key={s.status} to={`/admin/bookings?status=${s.status}`}>
              <div className="n">{page ? page.totalElements : '…'}</div>
              <div className="t">{s.label}</div>
              {amount ? <div className="t">{inrShort(amount)}</div> : null}
            </Link>
          );
        })}
      </div>
    </Card>
  );
}

function RecentBookings() {
  const { data, error, loading } = useApiData(() => bookingApi.list(), []);
  const recent = data?.content.slice(0, 5) ?? [];
  const name = useNames(recent.map((b) => b.buyerUserId));
  return (
    <Card title="Recent bookings" flush>
      {loading && <Spinner />}
      <ErrorAlert error={error} />
      {data && recent.length === 0 && <EmptyState icon="receipt" title="No bookings yet">Bookings made online or at the office show up here.</EmptyState>}
      {recent.length > 0 && (
        <div className="table-wrap" style={{ border: 'none', borderRadius: 0 }}>
          <table>
            <thead><tr><th>Booking</th><th>Customer</th><th>Plot</th><th className="right">Price</th><th>Status</th></tr></thead>
            <tbody>
              {recent.map((b) => (
                <tr key={b.id}>
                  <td><Link to={`/admin/bookings/${b.id}`}>{b.bookingNo}</Link><span className="sub">{dateTime(b.createdAt)}</span></td>
                  <td>{name(b.buyerUserId)}</td>
                  <td>{b.listingTitle}<span className="sub">{b.unitLabel}</span></td>
                  <td className="right num">{inr(b.unitPrice)}</td>
                  <td><StatusBadge status={b.status} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Card>
  );
}

const COUNTERS: { label: string; query: UserQuery }[] = [
  { label: 'All users', query: {} },
  { label: 'Customers', query: { userType: 'CUSTOMER' } },
  { label: 'Back-office users', query: { userType: 'BACK_OFFICE' } },
  { label: 'Locked', query: { status: 'LOCKED' } },
  { label: 'Pending invitation', query: { status: 'PENDING_INVITATION' } },
];

function UserCounters() {
  const { data, error, loading } = useApiData(
    () => Promise.all(COUNTERS.map((c) => adminApi.users({ ...c.query, size: 1 }).then((p) => p.totalElements))), []);
  if (loading) return <Spinner />;
  if (error) return <ErrorAlert error={error} />;
  return (
    <div className="stat-grid">
      {COUNTERS.map((c, i) => (
        <Stat key={c.label} label={c.label} value={data?.[i] ?? '—'}
          to={`/admin/users?${new URLSearchParams(c.query as Record<string, string>)}`} />
      ))}
    </div>
  );
}

function RecentFailedLogins() {
  const { data, error, loading } = useApiData(() => adminApi.loginAttempts({ success: false }), []);
  if (loading) return <Spinner />;
  if (error) return <ErrorAlert error={error} />;
  return (
    <div className="table-wrap">
      <table>
        <thead><tr><th>When</th><th>Email</th><th>Reason</th><th>IP</th></tr></thead>
        <tbody>
          {data?.content.slice(0, 10).map((a) => (
            <tr key={a.id}><td>{dateTime(a.createdAt)}</td><td>{a.email}</td><td>{a.failureReason}</td><td>{a.ipAddress}</td></tr>
          ))}
          {data?.content.length === 0 && <tr><td colSpan={4} className="muted">No failed logins.</td></tr>}
        </tbody>
      </table>
    </div>
  );
}

export function OfficeDashboardPage() {
  const { user, hasPermission, hasAnyPermission } = useAuth();
  const quick = QUICK.filter((q) => hasPermission(q.permission));
  return (
    <section>
      <header className="greeting page-header">
        <div>
          <h1>Dashboard</h1>
          <p>{greeting()}, {user?.firstName}. Here is what needs attention today.</p>
        </div>
      </header>

      {quick.length > 0 && (
        <div className="quick-actions">
          {quick.map((q) => <Link key={q.to} className="button" to={q.to}><Icon name={q.icon} size={16} /> {q.label}</Link>)}
        </div>
      )}

      <div className="section">
        <div className="section-title"><h2>Today's work</h2></div>
        <TodaysWork />
      </div>

      <Can permission="BOOKING_VIEW">
        <SalesPipeline />
        <RecentBookings />
      </Can>

      {hasAnyPermission(['USER_VIEW', 'AUDIT_LOG_VIEW']) && (
        <details className="card security-section">
          <summary>Security & accounts</summary>
          <Can permission="USER_VIEW"><h3 style={{ marginTop: '0.75rem' }}>Users</h3><UserCounters /></Can>
          <Can permission="AUDIT_LOG_VIEW"><h3>Recent failed logins</h3><RecentFailedLogins /></Can>
        </details>
      )}
    </section>
  );
}
