import { useState, type FormEvent } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { authApi } from '../../api/endpoints';
import { useAuth } from '../../auth/AuthContext';
import { homePathFor, loginPathFor } from '../../auth/permissions';
import { useAction, useApiData } from '../../hooks/useApiData';
import { Alert, ErrorAlert, Field, Spinner, formatDate } from '../ui';

/** Own profile (name / phone). Shared by the customer and admin account pages. */
export function ProfileForm() {
  const { user, reloadUser, hasPermission } = useAuth();
  const [form, setForm] = useState({ firstName: user?.firstName ?? '', lastName: user?.lastName ?? '', phone: user?.phone ?? '' });
  const { busy, error, message, run } = useAction();
  const canEdit = hasPermission('PROFILE_UPDATE_OWN');

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    await run(async () => {
      // A verified number only changes through OTP (PhoneVerification); send the current one, not this form's copy.
      const phone = user?.phoneVerified ? user.phone : form.phone || null;
      await authApi.updateMe({ firstName: form.firstName, lastName: form.lastName || null, phone: phone ?? null });
      await reloadUser();
    }, 'Profile saved.');
  }

  if (!user) return null;
  return (
    <section className="card">
      <h2>Profile</h2>
      <dl className="facts">
        <dt>Email</dt><dd>{user.email ? <>{user.email} {user.emailVerified ? '✓ verified' : '(not verified)'}</> : '—'}</dd>
        {user.phoneVerified && <><dt>Mobile</dt><dd>{user.phone} ✓ verified (sign-in number)</dd></>}
        <dt>Account</dt><dd>{user.userType === 'CUSTOMER' ? 'Customer' : 'Back-office'} · {user.roles.join(', ')}</dd>
        <dt>Last sign-in</dt><dd>{formatDate(user.lastLoginAt)}</dd>
      </dl>
      <form onSubmit={onSubmit}>
        <div className="row">
          <Field label="First name" required disabled={!canEdit} value={form.firstName}
            onChange={(e) => setForm({ ...form, firstName: e.target.value })} />
          <Field label="Last name" disabled={!canEdit} value={form.lastName}
            onChange={(e) => setForm({ ...form, lastName: e.target.value })} />
        </div>
        {!user.phoneVerified && (
          <Field label="Phone" type="tel" disabled={!canEdit} value={form.phone}
            onChange={(e) => setForm({ ...form, phone: e.target.value })} />
        )}
        {message && <Alert kind="success">{message}</Alert>}
        <ErrorAlert error={error} />
        {canEdit && <button type="submit" className="primary" disabled={busy}>Save profile</button>}
      </form>
    </section>
  );
}

export function ChangePasswordForm() {
  const { user, reloadUser } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const forced = !!user?.forcePasswordChange || !!(location.state as { forced?: boolean } | null)?.forced;
  const [form, setForm] = useState({ current: '', next: '', confirm: '', signOutOthers: true });
  const [mismatch, setMismatch] = useState(false);
  const { busy, error, message, run } = useAction();

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (form.next !== form.confirm) {
      setMismatch(true);
      return;
    }
    setMismatch(false);
    const done = await run(() => authApi.changePassword({
      currentPassword: form.current, newPassword: form.next, revokeOtherSessions: form.signOutOthers,
    }), 'Password changed.');
    if (done !== undefined) {
      setForm({ current: '', next: '', confirm: '', signOutOthers: true });
      const me = await reloadUser();
      if (forced && me) navigate(homePathFor(me), { replace: true });
    }
  }

  return (
    <section className="card">
      <h2>Change password</h2>
      {forced && <Alert kind="warning">You must choose a new password before continuing.</Alert>}
      <form onSubmit={onSubmit}>
        <Field label="Current password" type="password" autoComplete="current-password" required value={form.current}
          onChange={(e) => setForm({ ...form, current: e.target.value })} />
        <Field label="New password" type="password" autoComplete="new-password" required value={form.next}
          onChange={(e) => setForm({ ...form, next: e.target.value })} />
        <Field label="Confirm new password" type="password" autoComplete="new-password" required value={form.confirm}
          onChange={(e) => setForm({ ...form, confirm: e.target.value })} />
        <label className="checkbox">
          <input type="checkbox" checked={form.signOutOthers}
            onChange={(e) => setForm({ ...form, signOutOthers: e.target.checked })} /> Sign out my other devices
        </label>
        {mismatch && <Alert kind="error">Passwords do not match.</Alert>}
        {message && <Alert kind="success">{message}</Alert>}
        <ErrorAlert error={error} />
        <button type="submit" className="primary" disabled={busy}>Change password</button>
      </form>
    </section>
  );
}

/** "Chrome - Windows · last active 5 minutes ago · current session", with revoke. */
export function MySessions() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const { data, error, loading, reload } = useApiData(() => authApi.sessions(), []);
  const action = useAction();

  async function revoke(id: string) {
    await action.run(() => authApi.revokeSession(id));
    await reload();
  }

  async function signOutEverywhere() {
    await action.run(() => authApi.logoutAll());
    await logout().catch(() => undefined);
    navigate(loginPathFor(user?.userType === 'BACK_OFFICE' ? 'admin' : 'customer'));
  }

  return (
    <section className="card">
      <h2>Devices & sessions</h2>
      {loading && <Spinner />}
      <ErrorAlert error={error ?? action.error} />
      {data && (
        <ul className="sessions">
          {data.map((s) => (
            <li key={s.id}>
              <div>
                <strong>{s.deviceName ?? `${s.browser ?? 'Browser'} - ${s.operatingSystem ?? ''}`}</strong>
                {s.current && <span className="badge badge-active">This device</span>}
                <div className="muted">
                  {s.loginMethod === 'GOOGLE' ? 'Google' : 'Password'} · {s.ipAddress ?? 'unknown IP'} · last active {formatDate(s.lastUsedAt)}
                </div>
              </div>
              {!s.current && <button onClick={() => revoke(s.id)} disabled={action.busy}>Sign out</button>}
            </li>
          ))}
        </ul>
      )}
      <button className="danger" onClick={signOutEverywhere} disabled={action.busy}>Sign out of all devices</button>
    </section>
  );
}
