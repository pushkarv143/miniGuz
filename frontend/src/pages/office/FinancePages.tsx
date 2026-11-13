import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { financeApi, type AccountBalance, type Commission, type PaymentStatus, type Refund } from '../../api/business';
import { useAuth } from '../../auth/AuthContext';
import { Can } from '../../auth/Can';
import { Icon } from '../../components/Icon';
import {
  Alert, Card, EmptyState, ErrorAlert, Field, Modal, PageHeader, Pagination, Spinner, Stat, StatusBadge, Tabs, TextArea,
  toast,
} from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';
import { useNames } from '../../hooks/useNames';
import { dateTime, inr, relative } from '../../lib/format';
import { channelOf, counterReference } from './salesShared';
import './sales.css';

/* --- Payments --------------------------------------------------------------- */

const PAYMENT_TABS: { value: PaymentStatus | ''; label: string }[] = [
  { value: '', label: 'All' }, { value: 'SUCCEEDED', label: 'Received' }, { value: 'CREATED', label: 'Started online' },
  { value: 'FAILED', label: 'Failed' }, { value: 'REFUNDED', label: 'Refunded' },
];

export function PaymentsPage() {
  const [status, setStatus] = useState<PaymentStatus | ''>('');
  const [page, setPage] = useState(0);
  const { data, error, loading } = useApiData(() => financeApi.payments(status, page), [status, page]);
  const rows = data?.content ?? [];
  const received = rows.filter((p) => p.status === 'SUCCEEDED').reduce((s, p) => s + Number(p.amount), 0);
  const counter = rows.filter((p) => p.status === 'SUCCEEDED' && p.provider === 'counter').reduce((s, p) => s + Number(p.amount), 0);

  return (
    <section>
      <PageHeader title="Payments" subtitle="Money received for bookings, at the office counter and online. Record counter payments from a booking." />
      <div className="stat-grid">
        <Stat icon="wallet" label="Received (this page)" value={inr(received)} />
        <Stat icon="counter" label="At the counter" value={inr(counter)} />
        <Stat icon="external" label="Online" value={inr(received - counter)} />
      </div>
      <Tabs tabs={PAYMENT_TABS} value={status} onChange={(v) => { setPage(0); setStatus(v); }} />
      {loading && <Spinner />}
      <ErrorAlert error={error} />
      {data && rows.length === 0 && <EmptyState icon="wallet" title="No payments">Nothing matches this filter.</EmptyState>}
      {rows.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead><tr><th>Payment</th><th>Booking</th><th>Channel</th><th className="right">Amount</th><th>Status</th><th>Date</th></tr></thead>
            <tbody>{rows.map((p) => (
              <tr key={p.id}>
                <td>{p.paymentNo}{p.failureReason && <span className="sub">{p.failureReason}</span>}</td>
                <td><Link to={`/admin/bookings/${p.bookingId}`}>Open booking</Link></td>
                <td>{channelOf(p)}{p.provider === 'counter' && <span className="sub">{counterReference(p.reference)}</span>}</td>
                <td className="right num">{inr(p.amount)}</td>
                <td><StatusBadge status={p.status} /></td>
                <td>{dateTime(p.capturedAt ?? p.createdAt)}</td>
              </tr>
            ))}</tbody>
          </table>
        </div>
      )}
      {data && <Pagination page={data} onPage={setPage} />}
    </section>
  );
}

/* --- Refunds ------------------------------------------------------------------ */

export function RefundsPage() {
  const { data, error, loading, reload } = useApiData(financeApi.pendingRefunds, []);
  const [deciding, setDeciding] = useState<{ refund: Refund; approve: boolean } | null>(null);
  return (
    <section>
      <PageHeader title="Refunds" subtitle="Cancelled bookings with money paid become refund requests. Check each one, then pay it back or reject it." />
      <Alert kind="info">Approving executes the refund: online payments go back through the gateway, counter payments are
        recorded as paid back from the bank — hand the money over to the customer.</Alert>
      {loading && <Spinner />}
      <ErrorAlert error={error} />
      {data && data.length === 0 && <EmptyState icon="checkCircle" title="No refunds waiting">Refund requests from cancelled bookings appear here.</EmptyState>}
      <div className="stack">
        {data?.map((r) => (
          <div key={r.id} className="card" style={{ marginBottom: 0 }}>
            <div className="card-header">
              <div>
                <h3 style={{ margin: 0 }}>{inr(r.amount)} <span className="muted small">for {r.paymentNo}</span></h3>
                <span className="muted small">Requested {relative(r.createdAt)}</span>
              </div>
              <div className="actions tight">
                <button className="danger" onClick={() => setDeciding({ refund: r, approve: false })}>Reject</button>
                <button className="primary" onClick={() => setDeciding({ refund: r, approve: true })}>Approve & refund</button>
              </div>
            </div>
            <p className="small" style={{ margin: 0 }}>{r.reason}</p>
          </div>
        ))}
      </div>
      {deciding && <RefundDecision {...deciding} onClose={() => setDeciding(null)} onDone={() => { setDeciding(null); void reload(); }} />}
    </section>
  );
}

function RefundDecision({ refund, approve, onClose, onDone }: { refund: Refund; approve: boolean; onClose: () => void; onDone: () => void }) {
  const [reason, setReason] = useState('');
  const action = useAction();
  return (
    <Modal title={approve ? `Refund ${inr(refund.amount)}?` : 'Reject refund'} onClose={onClose}
      footer={<>
        <button onClick={onClose}>Back</button>
        <button className={approve ? 'primary' : 'danger'} disabled={action.busy || (!approve && !reason.trim())} onClick={async () => {
          if (await action.run(() => financeApi.refund(refund.id, approve, reason.trim() || undefined))) {
            toast(approve ? 'Refund processed' : 'Refund rejected');
            onDone();
          }
        }}>{approve ? 'Approve & refund' : 'Reject'}</button>
      </>}>
      {approve
        ? <p>{inr(refund.amount)} for payment {refund.paymentNo} will be paid back to the customer and the booking's paid amount reduced. This cannot be undone.</p>
        : <TextArea label="Why is it rejected?" required maxLength={400} value={reason} onChange={(e) => setReason(e.target.value)} />}
      <ErrorAlert error={action.error} />
    </Modal>
  );
}

/* --- Commissions ---------------------------------------------------------------- */

const COMMISSION_TABS: { value: Commission['status'] | ''; label: string }[] = [
  { value: 'ACCRUED', label: 'To approve' }, { value: 'APPROVED', label: 'To pay' }, { value: 'PAID', label: 'Paid' }, { value: '', label: 'All' },
];

export function CommissionsPage() {
  const [params, setParams] = useSearchParams();
  const status = (params.get('status') ?? 'ACCRUED') as Commission['status'] | '';
  const [page, setPage] = useState(0);
  const { user } = useAuth();
  const { data, error, loading, reload } = useApiData(() => financeApi.commissions(status, page), [status, page]);
  const rows = data?.content ?? [];
  const name = useNames(rows.flatMap((c) => [c.agentUserId, c.approvedBy, c.paidBy]));
  const [paying, setPaying] = useState<Commission | null>(null);
  const action = useAction();
  const total = rows.reduce((s, c) => s + Number(c.amount), 0);

  return (
    <section>
      <PageHeader title="Commissions" subtitle="Earned by the selling agent (and a sponsor override) when a sale is registered." />
      <Alert kind="info">Two-person rule: one colleague approves, a different one records the payout. Nobody approves or pays their own commission.</Alert>
      <Tabs tabs={COMMISSION_TABS} value={status} onChange={(v) => { setPage(0); setParams({ status: v }); }} />
      <ErrorAlert error={action.error} />
      {loading && <Spinner />}
      <ErrorAlert error={error} />
      {data && rows.length === 0 && <EmptyState icon="rupee" title="Nothing here">Commissions appear a few seconds after a registry is recorded.</EmptyState>}
      {rows.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead><tr><th>Agent</th><th>Type</th><th className="right">Sale</th><th className="right">Rate</th>
              <th className="right">Commission</th><th>Status</th><th>Trail</th><th /></tr></thead>
            <tbody>{rows.map((c) => (
              <tr key={c.id}>
                <td>{name(c.agentUserId)}<span className="sub">Booking #{c.bookingId}</span></td>
                <td>{c.level === 0 ? 'Selling agent' : 'Sponsor override'}</td>
                <td className="right num">{inr(c.baseAmount)}</td>
                <td className="right num">{c.ratePercent}%</td>
                <td className="right num strong">{inr(c.amount)}</td>
                <td><StatusBadge status={c.status} /></td>
                <td className="small">
                  {c.approvedBy && <div>Approved by {name(c.approvedBy)}</div>}
                  {c.paidBy && <div>Paid by {name(c.paidBy)} · {c.payoutReference}</div>}
                  {!c.approvedBy && <span className="muted">Accrued {relative(c.createdAt)}</span>}
                </td>
                <td className="actions">
                  {c.status === 'ACCRUED' && <Can permission="COMMISSION_APPROVE">
                    <button className="sm" disabled={action.busy || c.agentUserId === user?.id} onClick={async () => {
                      if (await action.run(() => financeApi.approveCommission(c.id))) { toast('Commission approved'); void reload(); }
                    }}>Approve</button>
                  </Can>}
                  {c.status === 'APPROVED' && <Can permission="COMMISSION_PAY">
                    <button className="sm primary" disabled={c.approvedBy === user?.id || c.agentUserId === user?.id}
                      title={c.approvedBy === user?.id ? 'You approved this one; a colleague records the payout' : undefined}
                      onClick={() => setPaying(c)}>Mark paid</button>
                  </Can>}
                </td>
              </tr>
            ))}</tbody>
            <tfoot><tr><td colSpan={4} className="right muted">Total on this page</td><td className="right num strong">{inr(total)}</td><td colSpan={3} /></tr></tfoot>
          </table>
        </div>
      )}
      {data && <Pagination page={data} onPage={setPage} />}
      {paying && <PayoutModal commission={paying} agent={name(paying.agentUserId)} onClose={() => setPaying(null)}
        onDone={() => { setPaying(null); void reload(); }} />}
    </section>
  );
}

function PayoutModal({ commission, agent, onClose, onDone }: { commission: Commission; agent: string; onClose: () => void; onDone: () => void }) {
  const [reference, setReference] = useState('');
  const action = useAction();
  return (
    <Modal title={`Pay ${inr(commission.amount)} to ${agent}`} onClose={onClose}
      footer={<>
        <button onClick={onClose}>Cancel</button>
        <button className="primary" disabled={!reference.trim() || action.busy} onClick={async () => {
          if (await action.run(() => financeApi.payCommission(commission.id, reference.trim()))) { toast('Payout recorded'); onDone(); }
        }}>Record payout</button>
      </>}>
      <p>Transfer the money from the bank first, then record the transfer reference here.</p>
      <Field label="NEFT / UTR reference" required maxLength={100} value={reference} onChange={(e) => setReference(e.target.value)} />
      <ErrorAlert error={action.error} />
    </Modal>
  );
}

/* --- Ledger ---------------------------------------------------------------------- */

export const ACCOUNT_LABEL: Record<string, { name: string; hint: string }> = {
  GATEWAY_CLEARING: { name: 'Payment gateway clearing', hint: 'Online money not yet settled to the bank' },
  BANK: { name: 'Bank', hint: 'Counter receipts minus payouts and counter refunds' },
  BUYER_ADVANCES: { name: 'Buyer advances', hint: 'Money held for sales not yet registered' },
  SELLER_PAYABLE: { name: 'Payable to sellers', hint: 'Sale price owed to land owners' },
  COMMISSION_PAYABLE: { name: 'Commission payable', hint: 'Owed to agents' },
  PLATFORM_REVENUE: { name: 'Platform revenue', hint: 'Fee earned on registered sales' },
  COMMISSION_EXPENSE: { name: 'Commission expense', hint: 'Commissions accrued' },
};

export const balanceOf = (rows: AccountBalance[] | null | undefined, account: string) =>
  rows?.find((r) => r.account === account)?.balance ?? 0;

export function LedgerPage() {
  const { data, error, loading } = useApiData(financeApi.balances, []);
  return (
    <section>
      <PageHeader title="Ledger" subtitle="Double-entry balances. Every payment, refund, sale and commission posts a balanced journal." />
      {loading && <Spinner />}
      <ErrorAlert error={error} />
      {data && (
        <>
          <div className="stat-grid">
            <Stat icon="trend" label="Platform revenue" value={inr(balanceOf(data, 'PLATFORM_REVENUE'))} />
            <Stat icon="wallet" label="Buyer advances held" value={inr(balanceOf(data, 'BUYER_ADVANCES'))} />
            <Stat icon="building" label="Owed to sellers" value={inr(balanceOf(data, 'SELLER_PAYABLE'))} />
            <Stat icon="rupee" label="Owed to agents" value={inr(balanceOf(data, 'COMMISSION_PAYABLE'))} />
          </div>
          <Card title="Accounts" flush>
            {data.length === 0 ? <EmptyState icon="audit" title="No entries yet">The first payment posts the first journal.</EmptyState> : (
              <div className="table-wrap" style={{ border: 'none', borderRadius: 0 }}>
                <table>
                  <thead><tr><th>Account</th><th className="right">Debits</th><th className="right">Credits</th><th className="right">Balance</th></tr></thead>
                  <tbody>{data.map((b) => (
                    <tr key={b.account}>
                      <td><strong>{ACCOUNT_LABEL[b.account]?.name ?? b.account}</strong><span className="sub">{ACCOUNT_LABEL[b.account]?.hint ?? b.account}</span></td>
                      <td className="right num">{inr(b.debits)}</td>
                      <td className="right num">{inr(b.credits)}</td>
                      <td className="right num strong">{inr(b.balance)}</td>
                    </tr>
                  ))}</tbody>
                </table>
              </div>
            )}
          </Card>
          <p className="muted small"><Icon name="info" size={14} /> Gateway settlement and payouts to sellers are not recorded yet, so the bank balance can go negative.</p>
        </>
      )}
    </section>
  );
}
