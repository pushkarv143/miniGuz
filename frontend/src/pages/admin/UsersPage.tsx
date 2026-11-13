import { useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { adminApi } from '../../api/endpoints';
import type { UserStatus, UserType } from '../../api/types';
import { useAuth } from '../../auth/AuthContext';
import { Can } from '../../auth/Can';
import { Alert, ErrorAlert, Field, Pagination, Spinner, StatusBadge, formatDate } from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';

const STATUSES: UserStatus[] = ['ACTIVE', 'PENDING_INVITATION', 'INACTIVE', 'LOCKED', 'SUSPENDED', 'DELETED'];

export function UsersPage() {
  const [params, setParams] = useSearchParams();
  const query = {
    page: Number(params.get('page') ?? 0),
    search: params.get('search') ?? '',
    status: (params.get('status') ?? '') as UserStatus | '',
    userType: (params.get('userType') ?? '') as UserType | '',
    roleId: params.get('roleId') ? Number(params.get('roleId')) : ('' as const),
    sort: params.get('sort') ?? 'createdAt,desc',
  };
  const [search, setSearch] = useState(query.search);
  const [inviting, setInviting] = useState(false);
  const users = useApiData(() => adminApi.users({ ...query, size: 20 }), [params.toString()]);
  const roles = useApiData(() => adminApi.roles(), []);

  function update(changes: Record<string, string | number>) {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v === '' ? next.delete(k) : next.set(k, String(v))));
    if (!('page' in changes)) next.delete('page');
    setParams(next);
  }

  return (
    <section>
      <div className="page-header">
        <h1>User management</h1>
        <Can permission="USER_CREATE"><button className="primary" onClick={() => setInviting(true)}>Invite user</button></Can>
      </div>
      {inviting && <InviteUser onDone={() => { setInviting(false); void users.reload(); }} />}

      <form className="filters" onSubmit={(e) => { e.preventDefault(); update({ search }); }}>
        <input aria-label="Search" placeholder="Search name or email" value={search} onChange={(e) => setSearch(e.target.value)} />
        <select aria-label="Status" value={query.status} onChange={(e) => update({ status: e.target.value })}>
          <option value="">All statuses (not deleted)</option>
          {STATUSES.map((s) => <option key={s} value={s}>{s}</option>)}
        </select>
        <select aria-label="User type" value={query.userType} onChange={(e) => update({ userType: e.target.value })}>
          <option value="">All user types</option>
          <option value="CUSTOMER">Customers</option>
          <option value="BACK_OFFICE">Back-office</option>
        </select>
        <select aria-label="Role" value={String(query.roleId)} onChange={(e) => update({ roleId: e.target.value })}>
          <option value="">All roles</option>
          {roles.data?.map((r) => <option key={r.id} value={r.id}>{r.name}</option>)}
        </select>
        <select aria-label="Sort" value={query.sort} onChange={(e) => update({ sort: e.target.value })}>
          <option value="createdAt,desc">Newest first</option>
          <option value="createdAt,asc">Oldest first</option>
          <option value="email,asc">Email A-Z</option>
          <option value="lastLoginAt,desc">Last login</option>
        </select>
        <button type="submit">Search</button>
      </form>

      <ErrorAlert error={users.error} />
      {users.loading && <Spinner />}
      {users.data && (
        <>
          <table>
            <thead><tr><th>Name</th><th>Email</th><th>Type</th><th>Roles</th><th>Status</th><th>Last login</th></tr></thead>
            <tbody>
              {users.data.content.map((u) => (
                <tr key={u.id}>
                  <td><Link to={`/admin/users/${u.id}`}>{u.firstName} {u.lastName}</Link></td>
                  <td>{u.email}</td>
                  <td>{u.userType === 'CUSTOMER' ? 'Customer' : 'Back-office'}</td>
                  <td>{u.roles.join(', ')}</td>
                  <td><StatusBadge status={u.status} />{u.temporarilyLocked && <StatusBadge status="LOCKED" />}</td>
                  <td>{formatDate(u.lastLoginAt)}</td>
                </tr>
              ))}
              {users.data.content.length === 0 && <tr><td colSpan={6} className="muted">No users match.</td></tr>}
            </tbody>
          </table>
          <Pagination page={users.data} onPage={(page) => update({ page })} />
        </>
      )}
    </section>
  );
}

function InviteUser({ onDone }: { onDone: () => void }) {
  const { hasPermission } = useAuth();
  const roles = useApiData(() => adminApi.roles(), []);
  const branches = useApiData(() => adminApi.branches(), []);
  const [form, setForm] = useState({ firstName: '', lastName: '', email: '', phone: '', branchId: '', teamId: '' });
  const [roleIds, setRoleIds] = useState<number[]>([]);
  const [noRole, setNoRole] = useState(false);
  const canAssignRoles = hasPermission('USER_ROLE_ASSIGN');
  const teams = useApiData(() => (form.branchId ? adminApi.teams(Number(form.branchId)) : Promise.resolve([])), [form.branchId]);
  const { busy, error, message, run } = useAction();

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (canAssignRoles && roleIds.length === 0) {
      setNoRole(true);
      return;
    }
    setNoRole(false);
    const created = await run(() => adminApi.createUser({
      firstName: form.firstName, lastName: form.lastName || undefined, email: form.email, phone: form.phone || undefined,
      roleIds, branchId: form.branchId ? Number(form.branchId) : null, teamId: form.teamId ? Number(form.teamId) : null,
    }), 'User created and invitation emailed.');
    if (created) setTimeout(onDone, 800);
  }

  return (
    <form className="card" onSubmit={onSubmit}>
      <h2>Invite a back-office user</h2>
      <div className="row">
        <Field label="First name" required value={form.firstName} onChange={(e) => setForm({ ...form, firstName: e.target.value })} />
        <Field label="Last name" value={form.lastName} onChange={(e) => setForm({ ...form, lastName: e.target.value })} />
      </div>
      <div className="row">
        <Field label="Email" type="email" required value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
        <Field label="Phone" type="tel" value={form.phone} onChange={(e) => setForm({ ...form, phone: e.target.value })} />
      </div>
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
      <Can permission="USER_ROLE_ASSIGN">
        <fieldset>
          <legend>Roles *</legend>
          {roles.data?.filter((r) => r.userType === 'BACK_OFFICE' && r.status === 'ACTIVE').map((r) => (
            <label key={r.id} className="checkbox">
              <input type="checkbox" checked={roleIds.includes(r.id)}
                onChange={(e) => setRoleIds(e.target.checked ? [...roleIds, r.id] : roleIds.filter((id) => id !== r.id))} />
              {r.name}{r.privileged && ' (privileged)'}
            </label>
          ))}
        </fieldset>
      </Can>
      {noRole && <Alert kind="error">Choose at least one role; without one the user can sign in but do nothing.</Alert>}
      {message && <Alert kind="success">{message}</Alert>}
      <ErrorAlert error={error} />
      <div className="actions">
        <button type="submit" className="primary" disabled={busy}>Send invitation</button>
        <button type="button" onClick={onDone}>Cancel</button>
      </div>
    </form>
  );
}
