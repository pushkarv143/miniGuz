import {
  bookingApi, financeApi, listingApi, type BookingStatus, type Commission, type ListingStatus,
} from '../../api/business';
import { useAuth } from '../../auth/AuthContext';
import { Card, EmptyState, ErrorAlert, PageHeader, Spinner, Stat } from '../../components/ui';
import { useApiData } from '../../hooks/useApiData';
import { humanize, inr } from '../../lib/format';
import { ACCOUNT_LABEL, balanceOf } from './FinancePages';
import './sales.css';

const BOOKING_STATUSES: BookingStatus[] = ['HELD', 'BOOKED', 'PAID', 'REGISTERED', 'CANCELLED', 'EXPIRED'];
const LISTING_STATUSES: ListingStatus[] = ['DRAFT', 'PUBLISHED', 'PAUSED', 'SOLD_OUT', 'CLOSED'];
const COMMISSION_STATUSES: Commission['status'][] = ['ACCRUED', 'APPROVED', 'PAID'];

function Bars({ rows, tone, money }: { rows: { label: string; value: number }[]; tone?: string; money?: boolean }) {
  const max = Math.max(1, ...rows.map((r) => r.value));
  return (
    <div className="bar-chart">
      {rows.map((r) => (
        <div key={r.label} className="bar-row">
          <span>{r.label}</span>
          <div className="bar-track"><div className={`bar-fill ${tone ?? ''}`} style={{ width: `${(r.value / max) * 100}%` }} /></div>
          <span className="right num strong">{money ? inr(r.value) : r.value}</span>
        </div>
      ))}
    </div>
  );
}

/** Settled outcomes as numbers; a failed call (no permission, network) counts as 0. */
const counts = (results: PromiseSettledResult<{ totalElements: number }>[] | null) =>
  results?.map((r) => (r.status === 'fulfilled' ? r.value.totalElements : 0)) ?? [];

export function ReportsPage() {
  const { hasPermission } = useAuth();
  const bookings = useApiData(() => (hasPermission('BOOKING_VIEW')
    ? Promise.allSettled(BOOKING_STATUSES.map((s) => bookingApi.list(s))) : Promise.resolve(null)), []);
  const listings = useApiData(() => (hasPermission('PROPERTY_APPROVE')
    ? Promise.allSettled(LISTING_STATUSES.map((s) => listingApi.manage(s))) : Promise.resolve(null)), []);
  const commissions = useApiData(() => (hasPermission('COMMISSION_VIEW')
    ? Promise.allSettled(COMMISSION_STATUSES.map((s) => financeApi.commissions(s))) : Promise.resolve(null)), []);
  const ledger = useApiData(financeApi.balances, []);

  const bookingCounts = counts(bookings.data);
  const listingCounts = counts(listings.data);
  const commissionTotals = commissions.data?.map((r) => (r.status === 'fulfilled'
    ? r.value.content.reduce((sum, c) => sum + Number(c.amount), 0) : 0)) ?? [];
  const sold = bookingCounts[BOOKING_STATUSES.indexOf('REGISTERED')] ?? 0;
  const live = (bookingCounts[0] ?? 0) + (bookingCounts[1] ?? 0) + (bookingCounts[2] ?? 0);
  const lost = (bookingCounts[4] ?? 0) + (bookingCounts[5] ?? 0);

  return (
    <section>
      <PageHeader title="Reports" subtitle="Where the business stands: bookings, listings, money owed and earned." />

      <div className="stat-grid">
        <Stat icon="trend" label="Platform revenue" value={ledger.data ? inr(balanceOf(ledger.data, 'PLATFORM_REVENUE')) : '…'} />
        <Stat icon="building" label="Owed to sellers" value={ledger.data ? inr(balanceOf(ledger.data, 'SELLER_PAYABLE')) : '…'} />
        <Stat icon="rupee" label="Owed to agents" value={ledger.data ? inr(balanceOf(ledger.data, 'COMMISSION_PAYABLE')) : '…'} />
        {hasPermission('BOOKING_VIEW') && <Stat icon="receipt" label="Units sold (registered)" value={bookings.data ? sold : '…'}
          hint={bookings.data ? `${live} in progress · ${lost} cancelled / expired` : undefined} />}
      </div>
      <ErrorAlert error={ledger.error} />

      <div className="split" style={{ gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))' }}>
        {hasPermission('BOOKING_VIEW') && (
          <Card title="Bookings by stage">
            {bookings.loading ? <Spinner /> : (
              <Bars rows={BOOKING_STATUSES.map((s, i) => ({ label: humanize(s), value: bookingCounts[i] ?? 0 }))} />
            )}
          </Card>
        )}
        {hasPermission('PROPERTY_APPROVE') && (
          <Card title="Listings by status">
            {listings.loading ? <Spinner /> : (
              <Bars tone="blue" rows={LISTING_STATUSES.map((s, i) => ({ label: humanize(s), value: listingCounts[i] ?? 0 }))} />
            )}
          </Card>
        )}
        {hasPermission('COMMISSION_VIEW') && (
          <Card title="Commissions (latest 50 per status)">
            {commissions.loading ? <Spinner /> : (
              <Bars tone="amber" money rows={COMMISSION_STATUSES.map((s, i) => ({ label: humanize(s), value: commissionTotals[i] ?? 0 }))} />
            )}
          </Card>
        )}
        <Card title="Ledger balances">
          {ledger.loading && <Spinner />}
          {ledger.data && ledger.data.length === 0 && <EmptyState icon="audit" title="No journals yet" />}
          {ledger.data && ledger.data.length > 0 && (
            <Bars tone="violet" money rows={ledger.data.map((b) => ({ label: ACCOUNT_LABEL[b.account]?.name ?? b.account, value: Math.abs(b.balance) }))} />
          )}
        </Card>
      </div>
    </section>
  );
}
