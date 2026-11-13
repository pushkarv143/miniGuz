import { useState, type FormEvent } from 'react';
import { adminApi } from '../../api/endpoints';
import type { Branch } from '../../api/types';
import { Can } from '../../auth/Can';
import { ChangePasswordForm, MySessions, ProfileForm } from '../../components/account/AccountSections';
import { Alert, ErrorAlert, Field, PageHeader, Spinner } from '../../components/ui';
import { useAction, useApiData } from '../../hooks/useApiData';

/** The signed-in employee's own profile, password and devices. */
export function AdminAccountPage() {
  return (
    <section>
      <PageHeader title="My account" subtitle="Your password, profile and signed-in devices." />
      <ChangePasswordForm />
      <ProfileForm />
      <MySessions />
    </section>
  );
}

/** Branches and teams - what TEAM and BRANCH permission scopes refer to. */
export function AdminSettingsPage() {
  const branches = useApiData(() => adminApi.branches(), []);
  return (
    <section>
      <PageHeader title="Settings"
        subtitle="Branches and teams decide who sees what: TEAM and BRANCH permission scopes refer to them." />
      <h2>Branches & teams</h2>
      <Can permission="SETTINGS_UPDATE"><CreateBranch onCreated={branches.reload} /></Can>
      <ErrorAlert error={branches.error} />
      {branches.loading && <Spinner />}
      {branches.data?.map((b) => <BranchCard key={b.id} branch={b} />)}
      {branches.data?.length === 0 && <p className="muted">No branches yet.</p>}
    </section>
  );
}

function CreateBranch({ onCreated }: { onCreated: () => void }) {
  const [form, setForm] = useState({ code: '', name: '' });
  const { busy, error, run } = useAction();
  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (await run(() => adminApi.createBranch(form))) {
      setForm({ code: '', name: '' });
      onCreated();
    }
  }
  return (
    <form className="card filters" onSubmit={onSubmit}>
      <Field label="Code" required placeholder="DEL" value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value.toUpperCase() })} />
      <Field label="Name" required placeholder="Delhi" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
      <button type="submit" className="primary" disabled={busy}>Add branch</button>
      <ErrorAlert error={error} />
    </form>
  );
}

function BranchCard({ branch }: { branch: Branch }) {
  const teams = useApiData(() => adminApi.teams(branch.id), [branch.id]);
  const [name, setName] = useState('');
  const { busy, error, message, run } = useAction();
  async function addTeam(event: FormEvent) {
    event.preventDefault();
    if (await run(() => adminApi.createTeam(branch.id, name), 'Team added.')) {
      setName('');
      await teams.reload();
    }
  }
  return (
    <section className="card">
      <h3>{branch.name} <code>{branch.code}</code></h3>
      <ul>{teams.data?.map((t) => <li key={t.id}>{t.name}</li>)}</ul>
      <Can permission="SETTINGS_UPDATE">
        <form className="filters" onSubmit={addTeam}>
          <input aria-label={`New team in ${branch.name}`} placeholder="New team name" required value={name} onChange={(e) => setName(e.target.value)} />
          <button type="submit" disabled={busy}>Add team</button>
        </form>
      </Can>
      {message && <Alert kind="success">{message}</Alert>}
      <ErrorAlert error={error} />
    </section>
  );
}
