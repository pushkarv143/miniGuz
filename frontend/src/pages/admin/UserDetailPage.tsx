import { useEffect, useState, type FormEvent } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { adminApi } from '../../api/endpoints';
import type { PermissionEffect, PermissionScope, PermissionView, UserDetail } from '../../api/types';
import { useAuth } from '../../auth/AuthContext';
import { Can } from '../../auth/Can';
import { Alert, ErrorAlert, Field, Spinner, StatusBadge, formatDate } from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';

export function UserDetailPage() {
  const id = Number(useParams().id);
  const { user: me } = useAuth();
  const detail = useApiData(() => adminApi.user(id), [id]);
  const self = me?.id === id;

  if (detail.loading && !detail.data) return <Spinner />;
  if (detail.error) return <ErrorAlert error={detail.error} />;
  if (!detail.data) return null;
  const d = detail.data;
  const refresh = (next?: UserDetail) => (next ? detail.setData(next) : void detail.reload());

  return (
    <section>
      <div className="page-header">
        <h1>{d.user.firstName} {d.user.lastName} <StatusBadge status={d.user.status} /></h1>
      </div>
      <dl className="facts card">
        <dt>Email</dt><dd>{d.user.email} {d.user.emailVerified ? '✓' : '(unverified)'}</dd>
        <dt>Type</dt><dd>{d.user.userType}</dd>
        <dt>Created</dt><dd>{formatDate(d.user.createdAt)}</dd>
        <dt>Last login</dt><dd>{formatDate(d.user.lastLoginAt)}</dd>
        <dt>Failed attempts</dt><dd>{d.failedLoginAttempts}{d.lockedUntil && ` · locked until ${formatDate(d.lockedUntil)}`}</dd>
        <dt>Password change pending</dt><dd>{d.forcePasswordChange ? 'Yes' : 'No'}</dd>
      </dl>
      {self && <Alert kind="info">This is your own account. Your roles, permissions and status can only be changed by another administrator.</Alert>}

      <Can permission="USER_UPDATE"><ProfileEditor detail={d} onSaved={refresh} /></Can>
      <AccountActions detail={d} self={self} onChanged={() => refresh()} />
      <RoleEditor detail={d} self={self} onSaved={refresh} />
      <PermissionEditor detail={d} self={self} onSaved={refresh} />
      <EffectivePermissions detail={d} />
      <Can permission="USER_SESSION_VIEW"><UserSessions userId={id} /></Can>
      <Can permission="USER_SESSION_VIEW"><LoginHistory userId={id} /></Can>
    </section>
  );
}

function ProfileEditor({ detail, onSaved }: { detail: UserDetail; onSaved: (d: UserDetail) => void }) {
  const u = detail.user;
  const [form, setForm] = useState({ firstName: u.firstName, lastName: u.lastName ?? '', phone: u.phone ?? '',
    branchId: u.branchId ? String(u.branchId) : '', teamId: u.teamId ? String(u.teamId) : '' });
  const branches = useApiData(() => adminApi.branches(), []);
  const teams = useApiData(() => (form.branchId ? adminApi.teams(Number(form.branchId)) : Promise.resolve([])), [form.branchId]);
  const { busy, error, message, run } = useAction();

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    const saved = await run(() => adminApi.updateUser(u.id, {
      firstName: form.firstName, lastName: form.lastName || null, phone: form.phone || null,
      branchId: form.branchId ? Number(form.branchId) : null, teamId: form.teamId ? Number(form.teamId) : null,
    }), 'Saved.');
    if (saved) onSaved(saved);
  }

  return (
    <form className="card" onSubmit={onSubmit}>
      <h2>Profile</h2>
      <div className="row">
        <Field label="First name" required value={form.firstName} onChange={(e) => setForm({ ...form, firstName: e.target.value })} />
        <Field label="Last name" value={form.lastName} onChange={(e) => setForm({ ...form, lastName: e.target.value })} />
        <Field label="Phone" value={form.phone} onChange={(e) => setForm({ ...form, phone: e.target.value })} />
      </div>
      {u.userType === 'BACK_OFFICE' && (
        <div className="row">
          <label className="field"><span>Branch</span>
            <select value={form.branchId} onChange={(e) => setForm({ ...form, branchId: e.target.value, teamId: '' })}>
              <option value="">None</option>
              {branches.data?.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
            </select>
          </label>
          <label className="field"><span>Team</span>
            <select value={form.teamId} disabled={!form.branchId} onChange={(e) => setForm({ ...form, teamId: e.target.value })}>
              <option value="">None</option>
              {teams.data?.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
            </select>
          </label>
        </div>
      )}
      {message && <Alert kind="success">{message}</Alert>}
      <ErrorAlert error={error} />
      <button type="submit" className="primary" disabled={busy}>Save profile</button>
    </form>
  );
}

function AccountActions({ detail, self, onChanged }: { detail: UserDetail; self: boolean; onChanged: () => void }) {
  const u = detail.user;
  const navigate = useNavigate();
  const { busy, error, message, run } = useAction();
  const act = async (label: string, done: string, action: () => Promise<unknown>, after?: () => void) => {
    if (!window.confirm(`${label} ${u.email}?`)) return;
    if ((await run(action, done)) !== undefined) (after ?? onChanged)();
  };
  if (self || u.status === 'DELETED') return null;

  return (
    <section className="card">
      <h2>Account</h2>
      <div className="actions">
        <Can permission="USER_UPDATE">
          {(u.status === 'INACTIVE' || u.status === 'SUSPENDED') &&
            <button onClick={() => act('Activate', 'Account activated.', () => adminApi.setStatus(u.id, 'activate'))} disabled={busy}>Activate</button>}
          {u.status !== 'INACTIVE' && u.status !== 'PENDING_INVITATION' &&
            <button onClick={() => act('Deactivate', 'Account deactivated.', () => adminApi.setStatus(u.id, 'deactivate'))} disabled={busy}>Deactivate</button>}
          {u.status === 'ACTIVE' &&
            <button onClick={() => act('Lock', 'Account locked.', () => adminApi.setStatus(u.id, 'lock'))} disabled={busy}>Lock</button>}
          {(u.status === 'LOCKED' || u.temporarilyLocked) &&
            <button onClick={() => act('Unlock', 'Account unlocked.', () => adminApi.setStatus(u.id, 'unlock'))} disabled={busy}>Unlock</button>}
          {u.status === 'ACTIVE' && <>
            <button onClick={() => act('Send a password reset email to', `Password reset email sent to ${u.email}.`,
              () => adminApi.sendPasswordReset(u.id))} disabled={busy}>Send password reset</button>
            <button onClick={() => act('Force a password change for', 'The user must change their password at next sign-in.',
              () => adminApi.forcePasswordChange(u.id))} disabled={busy}>Force password change</button>
          </>}
        </Can>
        <Can permission="USER_CREATE">
          {u.status === 'PENDING_INVITATION' &&
            <button onClick={() => act('Resend the invitation to', `Invitation sent again to ${u.email}.`,
              () => adminApi.resendInvitation(u.id))} disabled={busy}>Resend invitation</button>}
        </Can>
        <Can permission="USER_DELETE">
          <button className="danger" onClick={() => act('Delete', 'User deleted.', () => adminApi.deleteUser(u.id), () => navigate('/admin/users'))}
            disabled={busy}>Delete user</button>
        </Can>
      </div>
      {message && <Alert kind="success">{message}</Alert>}
      <ErrorAlert error={error} />
    </section>
  );
}

function RoleEditor({ detail, self, onSaved }: { detail: UserDetail; self: boolean; onSaved: (d: UserDetail) => void }) {
  const { hasPermission } = useAuth();
  const roles = useApiData(() => adminApi.roles(), []);
  const [selected, setSelected] = useState<number[]>(detail.roles.map((r) => r.id));
  const { busy, error, message, run } = useAction();
  useEffect(() => setSelected(detail.roles.map((r) => r.id)), [detail]);
  const editable = hasPermission('USER_ROLE_ASSIGN') && !self && detail.user.status !== 'DELETED';

  async function save() {
    const saved = await run(() => adminApi.setRoles(detail.user.id, selected), 'Roles updated.');
    if (saved) onSaved(saved);
  }

  return (
    <section className="card">
      <h2>Roles</h2>
      {!editable ? <p>{detail.roles.map((r) => r.name).join(', ') || 'No roles'}</p> : (
        <>
          <div className="checkbox-grid">
            {roles.data?.filter((r) => r.userType === detail.user.userType).map((r) => (
              <label key={r.id} className="checkbox">
                <input type="checkbox" checked={selected.includes(r.id)} disabled={r.status !== 'ACTIVE' && !selected.includes(r.id)}
                  onChange={(e) => setSelected(e.target.checked ? [...selected, r.id] : selected.filter((x) => x !== r.id))} />
                {r.name}{r.privileged && ' (privileged)'}
              </label>
            ))}
          </div>
          {message && <Alert kind="success">{message}</Alert>}
          <ErrorAlert error={error} />
          <button className="primary" onClick={save} disabled={busy}>Save roles</button>
        </>
      )}
    </section>
  );
}

type OverrideRow = { permissionId: number; effect: PermissionEffect; scope: PermissionScope | '' };

function PermissionEditor({ detail, self, onSaved }: { detail: UserDetail; self: boolean; onSaved: (d: UserDetail) => void }) {
  const { hasPermission } = useAuth();
  const catalogue = useApiData(() => adminApi.permissions(), []);
  const all: PermissionView[] = catalogue.data ? Object.values(catalogue.data).flat() : [];
  const toRows = (d: UserDetail): OverrideRow[] => d.overrides.map((o) => ({ permissionId: o.permissionId, effect: o.effect, scope: o.scope ?? '' }));
  const [rows, setRows] = useState<OverrideRow[]>(toRows(detail));
  const [adding, setAdding] = useState<OverrideRow>({ permissionId: 0, effect: 'ALLOW', scope: '' });
  const { busy, error, message, run } = useAction();
  useEffect(() => setRows(toRows(detail)), [detail]);
  const editable = hasPermission('USER_PERMISSION_ASSIGN') && !self && detail.user.status !== 'DELETED';
  const codeOf = (id: number) => all.find((p) => p.id === id)?.code ?? `#${id}`;

  async function save(next: OverrideRow[]) {
    const saved = await run(() => adminApi.setPermissions(detail.user.id, next.map((r) => ({
      permissionId: r.permissionId, effect: r.effect, scope: r.effect === 'ALLOW' && r.scope ? r.scope : null,
    }))), 'Permissions updated.');
    if (saved) onSaved(saved);
  }

  return (
    <section className="card">
      <h2>User-specific permissions</h2>
      <p className="muted">Explicit DENY always wins over roles; ALLOW adds a permission (optionally with its own scope).</p>
      <table>
        <thead><tr><th>Permission</th><th>Effect</th><th>Scope</th>{editable && <th />}</tr></thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.permissionId}>
              <td><code>{codeOf(r.permissionId)}</code></td>
              <td><StatusBadge status={r.effect} /></td>
              <td>{r.effect === 'ALLOW' ? r.scope || 'role scope / ALL' : '—'}</td>
              {editable && <td><button onClick={() => save(rows.filter((x) => x.permissionId !== r.permissionId))} disabled={busy}>Remove</button></td>}
            </tr>
          ))}
          {rows.length === 0 && <tr><td colSpan={4} className="muted">No user-specific permissions.</td></tr>}
        </tbody>
      </table>
      {editable && (
        <div className="filters">
          <select aria-label="Permission" value={adding.permissionId} onChange={(e) => setAdding({ ...adding, permissionId: Number(e.target.value) })}>
            <option value={0}>Choose a permission…</option>
            {all.filter((p) => !rows.some((r) => r.permissionId === p.id)).map((p) => (
              <option key={p.id} value={p.id}>{p.code}</option>
            ))}
          </select>
          <select aria-label="Effect" value={adding.effect} onChange={(e) => setAdding({ ...adding, effect: e.target.value as PermissionEffect })}>
            <option value="ALLOW">ALLOW</option>
            <option value="DENY">DENY</option>
          </select>
          {adding.effect === 'ALLOW' && (
            <select aria-label="Scope" value={adding.scope} onChange={(e) => setAdding({ ...adding, scope: e.target.value as PermissionScope | '' })}>
              <option value="">Role scope / ALL</option>
              {(['OWN', 'TEAM', 'BRANCH', 'ALL'] as const).map((s) => <option key={s} value={s}>{s}</option>)}
            </select>
          )}
          <button disabled={!adding.permissionId || busy} onClick={() => save([...rows, adding])}>Add</button>
        </div>
      )}
      {message && <Alert kind="success">{message}</Alert>}
      <ErrorAlert error={error} />
    </section>
  );
}

function EffectivePermissions({ detail }: { detail: UserDetail }) {
  return (
    <section className="card">
      <h2>Effective access</h2>
      <div className="chips">
        {[...detail.effectivePermissions].sort().map((p) => (
          <span key={p} className="chip">{p}{detail.scopes[p] && detail.scopes[p] !== 'ALL' && <em> · {detail.scopes[p]}</em>}</span>
        ))}
        {detail.effectivePermissions.length === 0 && <span className="muted">No permissions.</span>}
      </div>
    </section>
  );
}

function UserSessions({ userId }: { userId: number }) {
  const sessions = useApiData(() => adminApi.userSessions(userId), [userId]);
  const { busy, error, run } = useAction();
  const revoke = async (fn: () => Promise<unknown>) => { await run(fn); await sessions.reload(); };

  return (
    <section className="card">
      <h2>Active sessions</h2>
      <ErrorAlert error={sessions.error ?? error} />
      <table>
        <thead><tr><th>Device</th><th>IP</th><th>Method</th><th>Last used</th><Can permission="USER_SESSION_REVOKE"><th /></Can></tr></thead>
        <tbody>
          {sessions.data?.map((s) => (
            <tr key={s.id}>
              <td>{s.deviceName ?? s.userAgent?.slice(0, 40)}</td><td>{s.ipAddress}</td><td>{s.loginMethod}</td><td>{formatDate(s.lastUsedAt)}</td>
              <Can permission="USER_SESSION_REVOKE"><td><button disabled={busy} onClick={() => revoke(() => adminApi.revokeUserSession(userId, s.id))}>Revoke</button></td></Can>
            </tr>
          ))}
          {sessions.data?.length === 0 && <tr><td colSpan={5} className="muted">No active sessions.</td></tr>}
        </tbody>
      </table>
      <Can permission="USER_SESSION_REVOKE">
        {!!sessions.data?.length && <button className="danger" disabled={busy} onClick={() => revoke(() => adminApi.revokeAllUserSessions(userId))}>Revoke all</button>}
      </Can>
    </section>
  );
}

function LoginHistory({ userId }: { userId: number }) {
  const [page, setPage] = useState(0);
  const history = useApiData(() => adminApi.loginHistory(userId, page), [userId, page]);
  return (
    <section className="card">
      <h2>Login history</h2>
      <ErrorAlert error={history.error} />
      <table>
        <thead><tr><th>When</th><th>Result</th><th>Method</th><th>IP</th></tr></thead>
        <tbody>
          {history.data?.content.map((a) => (
            <tr key={a.id}>
              <td>{formatDate(a.createdAt)}</td>
              <td>{a.success ? 'Success' : `Failed (${a.failureReason})`}</td><td>{a.loginMethod}</td><td>{a.ipAddress}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {history.data && history.data.totalPages > 1 && (
        <div className="pagination">
          <button disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</button>
          <button disabled={page + 1 >= history.data.totalPages} onClick={() => setPage(page + 1)}>Next</button>
        </div>
      )}
    </section>
  );
}
