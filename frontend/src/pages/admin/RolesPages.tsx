import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { adminApi } from '../../api/endpoints';
import type { PermissionScope, RecordStatus, RoleView, UserType } from '../../api/types';
import { useAuth } from '../../auth/AuthContext';
import { Can } from '../../auth/Can';
import { Alert, ErrorAlert, Field, Spinner, StatusBadge } from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';

const SCOPES: PermissionScope[] = ['OWN', 'TEAM', 'BRANCH', 'ALL'];

export function RolesPage() {
  const roles = useApiData(() => adminApi.roles(), []);
  const [creating, setCreating] = useState(false);

  return (
    <section>
      <div className="page-header">
        <h1>Roles</h1>
        <Can permission="ROLE_CREATE"><button className="primary" onClick={() => setCreating(true)}>New role</button></Can>
      </div>
      {creating && <CreateRole onCancel={() => setCreating(false)} />}
      <ErrorAlert error={roles.error} />
      {roles.loading && <Spinner />}
      <table>
        <thead><tr><th>Role</th><th>For</th><th>Permissions</th><th>Users</th><th>Status</th></tr></thead>
        <tbody>
          {roles.data?.map((r) => (
            <tr key={r.id}>
              <td>
                <Link to={`/admin/roles/${r.id}`}>{r.name}</Link>
                {r.systemRole && <span className="badge">system</span>}
                {r.privileged && <span className="badge badge-locked">privileged</span>}
                <div className="muted">{r.description}</div>
              </td>
              <td>{r.userType}</td><td>{r.permissions.length}</td><td>{r.userCount}</td><td><StatusBadge status={r.status} /></td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

function CreateRole({ onCancel }: { onCancel: () => void }) {
  const navigate = useNavigate();
  const [form, setForm] = useState({ name: '', description: '', userType: 'BACK_OFFICE' as UserType });
  const { busy, error, run } = useAction();

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    const role = await run(() => adminApi.createRole({ ...form, name: form.name.toUpperCase() }));
    if (role) navigate(`/admin/roles/${role.id}`);
  }

  return (
    <form className="card" onSubmit={onSubmit}>
      <h2>New role</h2>
      <div className="row">
        <Field label="Name" required placeholder="REGIONAL_SALES_HEAD" value={form.name}
          onChange={(e) => setForm({ ...form, name: e.target.value })} hint="UPPER_SNAKE_CASE" />
        <label className="field"><span>For</span>
          <select value={form.userType} onChange={(e) => setForm({ ...form, userType: e.target.value as UserType })}>
            <option value="BACK_OFFICE">Back-office users</option>
            <option value="CUSTOMER">Customers</option>
          </select>
        </label>
      </div>
      <Field label="Description" value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />
      <p className="muted">Add permissions on the next screen.</p>
      <ErrorAlert error={error} />
      <div className="actions">
        <button type="submit" className="primary" disabled={busy}>Create role</button>
        <button type="button" onClick={onCancel}>Cancel</button>
      </div>
    </form>
  );
}

export function RoleDetailPage() {
  const id = Number(useParams().id);
  const role = useApiData(() => adminApi.role(id), [id]);
  if (role.loading && !role.data) return <Spinner />;
  if (role.error) return <ErrorAlert error={role.error} />;
  if (!role.data) return null;
  return (
    <section>
      <h1>{role.data.name} {role.data.privileged && <span className="badge badge-locked">privileged</span>}</h1>
      <p className="muted">{role.data.userCount} user(s) · for {role.data.userType}</p>
      <RoleMeta role={role.data} onSaved={role.setData} />
      <RolePermissionMatrix role={role.data} onSaved={role.setData} />
    </section>
  );
}

function RoleMeta({ role, onSaved }: { role: RoleView; onSaved: (r: RoleView) => void }) {
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const [form, setForm] = useState({ name: role.name, description: role.description ?? '', status: role.status });
  const { busy, error, message, run } = useAction();
  const canEdit = hasPermission('ROLE_UPDATE');

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    const saved = await run(() => adminApi.updateRole(role.id, { ...form, description: form.description || null }), 'Saved.');
    if (saved) onSaved(saved);
  }

  async function remove() {
    if (!window.confirm(`Delete role ${role.name}?`)) return;
    if ((await run(() => adminApi.deleteRole(role.id))) !== undefined) navigate('/admin/roles');
  }

  return (
    <form className="card" onSubmit={onSubmit}>
      <h2>Details</h2>
      <div className="row">
        <Field label="Name" required disabled={!canEdit || role.systemRole} value={form.name}
          onChange={(e) => setForm({ ...form, name: e.target.value.toUpperCase() })} hint={role.systemRole ? 'System roles cannot be renamed' : undefined} />
        <label className="field"><span>Status</span>
          <select disabled={!canEdit} value={form.status} onChange={(e) => setForm({ ...form, status: e.target.value as RecordStatus })}>
            <option value="ACTIVE">ACTIVE</option><option value="INACTIVE">INACTIVE</option>
          </select>
        </label>
      </div>
      <Field label="Description" disabled={!canEdit} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />
      {message && <Alert kind="success">{message}</Alert>}
      <ErrorAlert error={error} />
      <div className="actions">
        {canEdit && <button type="submit" className="primary" disabled={busy}>Save</button>}
        <Can permission="ROLE_DELETE">
          {!role.systemRole && <button type="button" className="danger" onClick={remove} disabled={busy}>Delete role</button>}
        </Can>
      </div>
    </form>
  );
}

function RolePermissionMatrix({ role, onSaved }: { role: RoleView; onSaved: (r: RoleView) => void }) {
  const { hasPermission } = useAuth();
  const catalogue = useApiData(() => adminApi.permissions(), []);
  const initial = () => Object.fromEntries(role.permissions.map((p) => [p.permissionId, p.scope])) as Record<number, PermissionScope>;
  const [selected, setSelected] = useState<Record<number, PermissionScope>>(initial);
  const { busy, error, message, run } = useAction();
  useEffect(() => setSelected(initial()), [role]); // eslint-disable-line react-hooks/exhaustive-deps
  const canEdit = hasPermission('ROLE_UPDATE');

  async function save() {
    const saved = await run(() => adminApi.setRolePermissions(role.id,
      Object.entries(selected).map(([permissionId, scope]) => ({ permissionId: Number(permissionId), scope }))),
      'Permissions saved; every holder of this role is affected immediately.');
    if (saved) onSaved(saved);
  }

  if (catalogue.loading) return <Spinner />;
  return (
    <section className="card">
      <h2>Permissions</h2>
      <ErrorAlert error={catalogue.error} />
      {catalogue.data && Object.entries(catalogue.data).map(([module, permissions]) => (
        <fieldset key={module}>
          <legend>{module}</legend>
          {permissions.map((p) => {
            const scope = selected[p.id];
            return (
              <div key={p.id} className="perm-row">
                <label className="checkbox">
                  <input type="checkbox" disabled={!canEdit} checked={scope !== undefined}
                    onChange={(e) => {
                      const next = { ...selected };
                      if (e.target.checked) next[p.id] = 'ALL'; else delete next[p.id];
                      setSelected(next);
                    }} />
                  <code>{p.code}</code> <span className="muted">{p.name}</span>
                  {p.status === 'INACTIVE' && <span className="badge badge-inactive">inactive</span>}
                </label>
                {scope !== undefined && (
                  <select aria-label={`Scope of ${p.code}`} disabled={!canEdit} value={scope}
                    onChange={(e) => setSelected({ ...selected, [p.id]: e.target.value as PermissionScope })}>
                    {SCOPES.map((s) => <option key={s} value={s}>{s}</option>)}
                  </select>
                )}
              </div>
            );
          })}
        </fieldset>
      ))}
      {message && <Alert kind="success">{message}</Alert>}
      <ErrorAlert error={error} />
      {canEdit && <button className="primary" onClick={save} disabled={busy}>Save permissions</button>}
    </section>
  );
}
