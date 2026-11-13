import { useEffect, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { authApi } from '../../api/endpoints';
import { AuthShell } from '../../components/AuthShell';
import { Alert, ErrorAlert, Field, Spinner } from '../../components/ui';
import { useAction } from '../../hooks/useApiData';

/** Target of the invitation email: /admin/activate-account?token=... */
export function ActivateAccountPage() {
  const [params] = useSearchParams();
  const token = params.get('token') ?? '';
  const [invitee, setInvitee] = useState<{ email: string; firstName: string } | null>(null);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [mismatch, setMismatch] = useState(false);
  const { busy, error, message, run } = useAction();

  useEffect(() => {
    if (!token) return;
    authApi.validateInvitation(token).then(setInvitee).catch(setLoadError);
  }, [token]);

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (password !== confirm) {
      setMismatch(true);
      return;
    }
    setMismatch(false);
    await run(() => authApi.acceptInvitation(token, password), 'Your account is active. You can now sign in.');
  }

  let body;
  if (!token) body = <><h1>Activate account</h1><Alert kind="error">This invitation link is incomplete.</Alert></>;
  else if (loadError) body = <><h1>Activate account</h1><ErrorAlert error={loadError} /></>;
  else if (!invitee) body = <Spinner />;
  else {
    body = (
      <>
        <h1>Welcome, {invitee.firstName}</h1>
        <p className="muted">Set a password for <strong>{invitee.email}</strong> to activate your MiniGaj Office account.</p>
        {message ? <><Alert kind="success">{message}</Alert><Link className="button primary" to="/admin/login">Sign in</Link></> : (
          <form onSubmit={onSubmit}>
            <Field label="Password" type="password" autoComplete="new-password" required value={password}
              onChange={(e) => setPassword(e.target.value)} hint="10+ characters with upper and lower case letters, a digit and a symbol." />
            <Field label="Confirm password" type="password" autoComplete="new-password" required value={confirm}
              onChange={(e) => setConfirm(e.target.value)} />
            {mismatch && <Alert kind="error">Passwords do not match.</Alert>}
            <ErrorAlert error={error} />
            <button type="submit" className="primary" disabled={busy}>Activate account</button>
          </form>
        )}
      </>
    );
  }

  return <AuthShell variant="office"><section className="auth-card">{body}</section></AuthShell>;
}
