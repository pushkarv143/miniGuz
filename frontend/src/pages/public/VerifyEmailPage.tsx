import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import { authApi } from '../../api/endpoints';
import { AuthShell } from '../../components/AuthShell';
import { Alert, ErrorAlert, Field, Spinner } from '../../components/ui';
import { useAction } from '../../hooks/useApiData';

/** /verify-email?token=... verifies automatically; without a token it offers to resend the link. */
export function VerifyEmailPage() {
  const [params] = useSearchParams();
  const location = useLocation();
  const token = params.get('token');
  const [state, setState] = useState<'verifying' | 'verified' | 'failed' | 'idle'>(token ? 'verifying' : 'idle');
  const [verifyError, setVerifyError] = useState<unknown>(null);
  const started = useRef(false);
  const [email, setEmail] = useState((location.state as { email?: string } | null)?.email ?? '');
  const resend = useAction();

  useEffect(() => {
    // Tokens are single use: guard against React StrictMode running the effect twice.
    if (!token || started.current) return;
    started.current = true;
    authApi.verifyEmail(token)
      .then(() => setState('verified'))
      .catch((e) => { setVerifyError(e); setState('failed'); });
  }, [token]);

  async function onResend(event: FormEvent) {
    event.preventDefault();
    await resend.run(() => authApi.resendVerification(email), 'If this email needs verification, a new link has been sent.');
  }

  return (
    <AuthShell>
      <section className="auth-card">
        <h1>Email verification</h1>
        {state === 'verifying' && <Spinner label="Verifying…" />}
        {state === 'verified' && <><Alert kind="success">Your email is verified.</Alert><Link className="button primary" to="/login/email">Sign in</Link></>}
        {state === 'failed' && <ErrorAlert error={verifyError} />}
        {(state === 'failed' || state === 'idle') && (
          <form onSubmit={onResend}>
            <p className="muted">Need a new link? We will send it to your inbox.</p>
            <Field label="Email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
            {resend.message && <Alert kind="success">{resend.message}</Alert>}
            <ErrorAlert error={resend.error} />
            <button type="submit" disabled={resend.busy}>Resend verification email</button>
          </form>
        )}
      </section>
    </AuthShell>
  );
}
