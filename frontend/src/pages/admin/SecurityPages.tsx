import { useState } from 'react';
import { Link } from 'react-router-dom';
import { adminApi } from '../../api/endpoints';
import { Can } from '../../auth/Can';
import { ErrorAlert, Pagination, Spinner, StatusBadge, formatDate } from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';

export function SessionsPage() {
  const [page, setPage] = useState(0);
  const [active, setActive] = useState(true);
  const sessions = useApiData(() => adminApi.sessions({ page, active }), [page, active]);
  const { busy, error, run } = useAction();

  return (
    <section>
      <h1>Sessions</h1>
      <label className="checkbox">
        <input type="checkbox" checked={active} onChange={(e) => { setActive(e.target.checked); setPage(0); }} />
        Active only (untick to include revoked and expired)
      </label>
      <ErrorAlert error={sessions.error ?? error} />
      {sessions.loading && <Spinner />}
      {sessions.data && (
        <>
          <table>
            <thead><tr><th>User</th><th>Device</th><th>IP</th><th>Method</th><th>Last used</th><th>State</th><Can permission="USER_SESSION_REVOKE"><th /></Can></tr></thead>
            <tbody>
              {sessions.data.content.map((s) => (
                <tr key={s.id}>
                  <td><Link to={`/admin/users/${s.userId}`}>{s.userEmail}</Link></td>
                  <td>{s.deviceName ?? s.userAgent?.slice(0, 40)}</td>
                  <td>{s.ipAddress}</td><td>{s.loginMethod}</td><td>{formatDate(s.lastUsedAt)}</td>
                  <td>{s.active ? <StatusBadge status="ACTIVE" /> : <span className="muted">{s.revokeReason ?? 'expired'}</span>}</td>
                  <Can permission="USER_SESSION_REVOKE">
                    <td>{s.active && <button disabled={busy} onClick={async () => {
                      await run(() => adminApi.revokeUserSession(s.userId, s.id));
                      await sessions.reload();
                    }}>Revoke</button>}</td>
                  </Can>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={sessions.data} onPage={setPage} />
        </>
      )}
    </section>
  );
}

const AUDIT_ACTIONS = ['LOGIN_SUCCESS', 'LOGIN_FAILED', 'LOGOUT', 'PASSWORD_CHANGED', 'PASSWORD_RESET', 'USER_CREATED',
  'USER_UPDATED', 'USER_ACTIVATED', 'USER_DEACTIVATED', 'USER_LOCKED', 'USER_UNLOCKED', 'USER_DELETED', 'ROLE_ASSIGNED',
  'ROLE_REMOVED', 'PERMISSION_GRANTED', 'PERMISSION_REVOKED', 'PERMISSION_DENIED', 'SESSION_REVOKED', 'TOKEN_REUSE_DETECTED'];

export function AuditLogsPage() {
  const [tab, setTab] = useState<'audit' | 'logins'>('audit');
  return (
    <section>
      <h1>Audit & security</h1>
      <div className="tabs">
        <button className={tab === 'audit' ? 'active' : ''} onClick={() => setTab('audit')}>Audit trail</button>
        <button className={tab === 'logins' ? 'active' : ''} onClick={() => setTab('logins')}>Login attempts</button>
      </div>
      {tab === 'audit' ? <AuditTrail /> : <LoginAttempts />}
    </section>
  );
}

function AuditTrail() {
  const [page, setPage] = useState(0);
  const [action, setAction] = useState('');
  const [entityType, setEntityType] = useState('');
  const logs = useApiData(() => adminApi.auditLogs({ page, action, entityType }), [page, action, entityType]);

  return (
    <>
      <div className="filters">
        <select aria-label="Action" value={action} onChange={(e) => { setAction(e.target.value); setPage(0); }}>
          <option value="">All actions</option>
          {AUDIT_ACTIONS.map((a) => <option key={a} value={a}>{a}</option>)}
        </select>
        <select aria-label="Entity" value={entityType} onChange={(e) => { setEntityType(e.target.value); setPage(0); }}>
          <option value="">All entities</option>
          {['USER', 'ROLE', 'PERMISSION', 'SESSION', 'BRANCH', 'TEAM'].map((t) => <option key={t} value={t}>{t}</option>)}
        </select>
      </div>
      <ErrorAlert error={logs.error} />
      {logs.loading && <Spinner />}
      {logs.data && (
        <>
          <table>
            <thead><tr><th>When</th><th>Actor</th><th>Action</th><th>Target</th><th>Change</th><th>IP</th></tr></thead>
            <tbody>
              {logs.data.content.map((l) => (
                <tr key={l.id}>
                  <td>{formatDate(l.createdAt)}</td>
                  <td>{l.actorUserId ? <Link to={`/admin/users/${l.actorUserId}`}>#{l.actorUserId}</Link> : 'system'}</td>
                  <td><code>{l.action}</code></td>
                  <td>{l.entityType} {l.entityId}</td>
                  <td>
                    <details>
                      <summary>view</summary>
                      {l.oldValue != null && <pre>old: {JSON.stringify(l.oldValue, null, 2)}</pre>}
                      {l.newValue != null && <pre>new: {JSON.stringify(l.newValue, null, 2)}</pre>}
                    </details>
                  </td>
                  <td>{l.ipAddress}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={logs.data} onPage={setPage} />
        </>
      )}
    </>
  );
}

function LoginAttempts() {
  const [page, setPage] = useState(0);
  const [failedOnly, setFailedOnly] = useState(true);
  const attempts = useApiData(() => adminApi.loginAttempts({ page, success: failedOnly ? false : '' }), [page, failedOnly]);
  return (
    <>
      <label className="checkbox">
        <input type="checkbox" checked={failedOnly} onChange={(e) => { setFailedOnly(e.target.checked); setPage(0); }} /> Failed only
      </label>
      <ErrorAlert error={attempts.error} />
      {attempts.data && (
        <>
          <table>
            <thead><tr><th>When</th><th>Email</th><th>Result</th><th>Method</th><th>IP</th></tr></thead>
            <tbody>
              {attempts.data.content.map((a) => (
                <tr key={a.id}>
                  <td>{formatDate(a.createdAt)}</td><td>{a.email}</td>
                  <td>{a.success ? 'Success' : `Failed (${a.failureReason})`}</td><td>{a.loginMethod}</td><td>{a.ipAddress}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={attempts.data} onPage={setPage} />
        </>
      )}
    </>
  );
}
