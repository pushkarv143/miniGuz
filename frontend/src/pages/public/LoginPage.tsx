import { useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { ApiError } from '../../api/client';
import { authApi } from '../../api/endpoints';
import { useAuth } from '../../auth/AuthContext';
import { homePathFor } from '../../auth/permissions';
import { AuthShell } from '../../components/AuthShell';
import { Icon } from '../../components/Icon';
import { ErrorAlert, Field } from '../../components/ui';

/**
 * Customer and back-office sign-in are separate pages calling separate endpoints:
 * a customer account cannot sign in on the admin page and vice versa.
 */
export function LoginPage({ area }: { area: 'customer' | 'admin' }) {
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const from = (location.state as { from?: string } | null)?.from;
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const admin = area === 'admin';

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const user = await login(admin ? 'backoffice' : 'customer', email, password);
      navigate(from && !user.forcePasswordChange ? from : homePathFor(user), { replace: true });
    } catch (e) {
      setError(e);
    } finally {
      setBusy(false);
    }
  }

  const unverified = error instanceof ApiError && error.code === 'EMAIL_NOT_VERIFIED';

  return (
    <AuthShell variant={admin ? 'office' : 'customer'}>
      <section className="auth-card">
        <h1>{admin ? 'Admin login' : 'Customer login'}</h1>
        <p className="muted">
          {admin ? 'Staff and agents of MiniGaj. Use the email your invitation was sent to.'
            : 'Welcome back. Sign in to see your saved plots, bookings and portfolio.'}
        </p>
        <form onSubmit={onSubmit}>
          <Field label="Email" type="email" autoComplete="username" required value={email}
            onChange={(e) => setEmail(e.target.value)} />
          <Field label="Password" type="password" autoComplete="current-password" required value={password}
            onChange={(e) => setPassword(e.target.value)} />
          <ErrorAlert error={error} />
          {unverified && <p><Link to="/verify-email" state={{ email }}>Resend the verification email</Link></p>}
          <button type="submit" className="primary" disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</button>
        </form>
        {!admin && (
          <>
            <div className="divider">or</div>
            <Link className="button wide" to="/login" state={location.state}><Icon name="phone" size={16} /> Sign in with mobile OTP</Link>
            {/* A full-page redirect: Google sign-in cannot run inside fetch. */}
            <a className="button google" href={authApi.googleStartUrl()}>Continue with Google</a>
            <p className="muted small" style={{ marginTop: '0.6rem' }}>
              By continuing with Google you accept the Terms of Use and the Privacy Policy.
            </p>
          </>
        )}
        <div className="links">
          <Link to={admin ? '/admin/forgot-password' : '/forgot-password'}>Forgot password?</Link>
          {!admin && <span>New to MiniGaj? <Link to="/login">Sign up with your mobile</Link></span>}
          {admin ? <Link to="/login">Customer? Sign in here</Link> : <Link to="/">← Back to plots</Link>}
        </div>
      </section>
    </AuthShell>
  );
}
