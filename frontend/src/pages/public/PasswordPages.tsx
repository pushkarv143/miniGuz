import { useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { authApi } from '../../api/endpoints';
import { AuthShell } from '../../components/AuthShell';
import { Alert, ErrorAlert, Field } from '../../components/ui';
import { useAction } from '../../hooks/useApiData';

export function ForgotPasswordPage({ area }: { area: 'customer' | 'admin' }) {
  const [email, setEmail] = useState('');
  const { busy, error, message, run } = useAction();

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    // The server answers the same for unknown emails; so do we.
    await run(() => authApi.forgotPassword(email),
      'If an account exists for this email, a password reset link has been sent.');
  }

  return (
    <AuthShell variant={area === 'admin' ? 'office' : 'customer'}>
      <section className="auth-card">
        <h1>Reset your password</h1>
        <p className="muted">Enter the email you sign in with. We will send you a link to choose a new password.</p>
        {message ? <Alert kind="success">{message}</Alert> : (
          <form onSubmit={onSubmit}>
            <Field label="Email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
            <ErrorAlert error={error} />
            <button type="submit" className="primary" disabled={busy}>Send reset link</button>
          </form>
        )}
        <div className="links"><Link to={area === 'admin' ? '/admin/login' : '/login/email'}>Back to sign in</Link></div>
      </section>
    </AuthShell>
  );
}

/** Target of the emailed link: /reset-password?token=... (admin: /admin/reset-password). */
export function ResetPasswordPage({ area }: { area: 'customer' | 'admin' }) {
  const [params] = useSearchParams();
  const token = params.get('token') ?? '';
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [mismatch, setMismatch] = useState(false);
  const { busy, error, message, run } = useAction();
  const loginPath = area === 'admin' ? '/admin/login' : '/login/email';
  const variant = area === 'admin' ? 'office' : 'customer';

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (password !== confirm) {
      setMismatch(true);
      return;
    }
    setMismatch(false);
    await run(() => authApi.resetPassword(token, password),
      'Your password has been reset and every device was signed out. Sign in with the new password.');
  }

  if (!token) {
    return (
      <AuthShell variant={variant}>
        <section className="auth-card">
          <h1>Choose a new password</h1>
          <Alert kind="error">This reset link is incomplete.</Alert>
          <div className="links"><Link to={area === 'admin' ? '/admin/forgot-password' : '/forgot-password'}>Request a new link</Link></div>
        </section>
      </AuthShell>
    );
  }

  return (
    <AuthShell variant={variant}>
      <section className="auth-card">
        <h1>Choose a new password</h1>
        {message ? <><Alert kind="success">{message}</Alert><Link className="button primary" to={loginPath}>Sign in</Link></> : (
          <form onSubmit={onSubmit}>
            <Field label="New password" type="password" autoComplete="new-password" required value={password}
              onChange={(e) => setPassword(e.target.value)} hint="10+ characters with upper and lower case letters, a digit and a symbol." />
            <Field label="Confirm new password" type="password" autoComplete="new-password" required value={confirm}
              onChange={(e) => setConfirm(e.target.value)} />
            {mismatch && <Alert kind="error">Passwords do not match.</Alert>}
            <ErrorAlert error={error} />
            <button type="submit" className="primary" disabled={busy}>Set new password</button>
          </form>
        )}
      </section>
    </AuthShell>
  );
}
