import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { authApi } from '../../api/endpoints';
import { useAuth } from '../../auth/AuthContext';
import { homePathFor } from '../../auth/permissions';
import { AuthShell } from '../../components/AuthShell';
import { Alert, ErrorAlert, Spinner } from '../../components/ui';

const MESSAGES: Record<string, string> = {
  GOOGLE_LOGIN_CANCELLED: 'Google sign-in was cancelled.',
  GOOGLE_ACCOUNT_NOT_ALLOWED: 'This account cannot sign in with Google. Employees use the back-office sign-in.',
  ACCOUNT_INACTIVE: 'Your account is not active.',
  ACCOUNT_LOCKED: 'Your account is locked.',
  OAUTH_STATE_INVALID: 'The sign-in request expired. Please try again.',
  GOOGLE_LOGIN_FAILED: 'Google sign-in could not be completed. Please try again.',
};

/**
 * The backend redirects here with #code=... (one-time, 60 s) or #error=CODE.
 * The fragment never reaches any server; we exchange the code for tokens.
 */
export function GoogleCallbackPage() {
  const { loginWithTokens } = useAuth();
  const navigate = useNavigate();
  const [error, setError] = useState<unknown>(null);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const started = useRef(false);

  useEffect(() => {
    if (started.current) return; // single-use code: never exchange twice
    started.current = true;
    const fragment = new URLSearchParams(window.location.hash.replace(/^#/, ''));
    window.history.replaceState(null, '', window.location.pathname); // drop the code from the address bar
    const code = fragment.get('code');
    const failure = fragment.get('error');
    if (failure || !code) {
      setErrorCode(failure ?? 'GOOGLE_LOGIN_FAILED');
      return;
    }
    authApi.googleExchange(code)
      .then(loginWithTokens)
      .then((user) => navigate(homePathFor(user), { replace: true }))
      .catch(setError);
  }, [loginWithTokens, navigate]);

  return (
    <AuthShell>
      <section className="auth-card">
        <h1>Google sign-in</h1>
        {!error && !errorCode && <Spinner label="Signing you in…" />}
        {errorCode && <Alert kind="error">{MESSAGES[errorCode] ?? 'Google sign-in failed.'}</Alert>}
        <ErrorAlert error={error} />
        {(error || errorCode) && <Link className="button" to="/login">Back to sign in</Link>}
      </section>
    </AuthShell>
  );
}
