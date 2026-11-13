import { useState, type FormEvent } from 'react';
import { adminApi } from '../../api/endpoints';
import type { PermissionView } from '../../api/types';
import { useAuth } from '../../auth/AuthContext';
import { Can } from '../../auth/Can';
import { Alert, ErrorAlert, Field, Spinner, StatusBadge } from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';

export function PermissionsPage() {
  const catalogue = useApiData(() => adminApi.permissions(), []);
  const { hasPermission } = useAuth();
  const toggle = useAction();

  async function setStatus(p: PermissionView) {
    const next = p.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    if (next === 'INACTIVE' && !window.confirm(`Disable ${p.code} for everyone?`)) return;
    await toggle.run(() => adminApi.updatePermission(p.id, { name: p.name, description: p.description, status: next }));
    await catalogue.reload();
  }

  return (
    <section>
      <h1>Permissions</h1>
      <p className="muted">Format RESOURCE_ACTION. Disabling a permission removes it from every role and user at once.</p>
      <Can permission="PERMISSION_CREATE"><CreatePermission onCreated={catalogue.reload} /></Can>
      <ErrorAlert error={catalogue.error ?? toggle.error} />
      {catalogue.loading && <Spinner />}
      {catalogue.data && Object.entries(catalogue.data).map(([module, permissions]) => (
        <section key={module} className="card">
          <h2>{module}</h2>
          <table>
            <thead><tr><th>Code</th><th>Name</th><th>Status</th>{hasPermission('PERMISSION_UPDATE') && <th />}</tr></thead>
            <tbody>
              {permissions.map((p) => (
                <tr key={p.id}>
                  <td><code>{p.code}</code></td>
                  <td>{p.name}<div className="muted">{p.description}</div></td>
                  <td><StatusBadge status={p.status} /></td>
                  {hasPermission('PERMISSION_UPDATE') && (
                    <td><button disabled={toggle.busy} onClick={() => setStatus(p)}>{p.status === 'ACTIVE' ? 'Disable' : 'Enable'}</button></td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      ))}
    </section>
  );
}

function CreatePermission({ onCreated }: { onCreated: () => void }) {
  const [form, setForm] = useState({ module: '', action: '', name: '', description: '' });
  const { busy, error, message, run } = useAction();
  const code = form.module && form.action ? `${form.module}_${form.action}` : '';

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    const created = await run(() => adminApi.createPermission({ ...form, code, description: form.description || undefined }),
      `${code} created (SUPER_ADMIN receives it automatically).`);
    if (created) {
      setForm({ module: '', action: '', name: '', description: '' });
      onCreated();
    }
  }

  return (
    <form className="card" onSubmit={onSubmit}>
      <h2>New permission</h2>
      <div className="row">
        <Field label="Module" required placeholder="LEAD" value={form.module}
          onChange={(e) => setForm({ ...form, module: e.target.value.toUpperCase().replace(/[^A-Z_]/g, '') })} />
        <Field label="Action" required placeholder="EXPORT" value={form.action}
          onChange={(e) => setForm({ ...form, action: e.target.value.toUpperCase().replace(/[^A-Z0-9_]/g, '') })} />
        <Field label="Name" required placeholder="Export leads" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
      </div>
      <Field label="Description" value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />
      {code && <p>Code: <code>{code}</code></p>}
      {message && <Alert kind="success">{message}</Alert>}
      <ErrorAlert error={error} />
      <button type="submit" className="primary" disabled={busy || !code}>Create permission</button>
    </form>
  );
}
