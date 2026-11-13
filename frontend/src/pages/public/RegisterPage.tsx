import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { authApi } from '../../api/endpoints';
import { AuthShell } from '../../components/AuthShell';
import { Alert, ErrorAlert, Field } from '../../components/ui';
import { useAction } from '../../hooks/useApiData';

/** Terms + privacy acceptance (required) and the marketing opt-in (optional), shared by both sign-up forms. */
export function ConsentCheckboxes({ accepted, marketing, onAccepted, onMarketing }: {
  accepted: boolean; marketing: boolean; onAccepted: (v: boolean) => void; onMarketing: (v: boolean) => void;
}) {
  return (
    <>
      <label className="checkbox">
        <input type="checkbox" required checked={accepted} onChange={(e) => onAccepted(e.target.checked)} />
        I accept the Terms of Use and the Privacy Policy
      </label>
      <label className="checkbox">
        <input type="checkbox" checked={marketing} onChange={(e) => onMarketing(e.target.checked)} />
        Send me offers and new listings (optional)
      </label>
    </>
  );
}

export function RegisterPage() {
  const [form, setForm] = useState({ firstName: '', lastName: '', email: '', phone: '', password: '', confirm: '' });
  const [accepted, setAccepted] = useState(false);
  const [marketing, setMarketing] = useState(false);
  const [mismatch, setMismatch] = useState(false);
  const { busy, error, message, run } = useAction();
  const set = (key: keyof typeof form) => (e: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [key]: e.target.value });

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (form.password !== form.confirm) {
      setMismatch(true);
      return;
    }
    setMismatch(false);
    await run(() => authApi.register({
      firstName: form.firstName, lastName: form.lastName || undefined, email: form.email,
      phone: form.phone || undefined, password: form.password, acceptTerms: accepted, marketingOptIn: marketing,
    }), 'Registration successful. Check your inbox to verify your email, then sign in.');
  }

  if (message) {
    return (
      <AuthShell>
        <section className="auth-card">
          <h1>Almost there</h1>
          <Alert kind="success">{message}</Alert>
          <Link className="button primary" to="/login">Go to sign in</Link>
        </section>
      </AuthShell>
    );
  }

  return (
    <AuthShell>
      <section className="auth-card">
        <h1>Create your account</h1>
        <p className="muted">Save plots, ask sellers questions and book online. Prefer your mobile? <Link to="/login/phone">Sign up with OTP</Link></p>
        <form onSubmit={onSubmit}>
          <div className="grid-2">
            <Field label="First name" required value={form.firstName} onChange={set('firstName')} />
            <Field label="Last name" value={form.lastName} onChange={set('lastName')} />
          </div>
          <Field label="Email" type="email" autoComplete="email" required value={form.email} onChange={set('email')} />
          <Field label="Phone (optional)" type="tel" placeholder="98765 43210" value={form.phone} onChange={set('phone')} />
          <Field label="Password" type="password" autoComplete="new-password" required value={form.password}
            onChange={set('password')} hint="10+ characters with upper and lower case letters, a digit and a symbol." />
          <Field label="Confirm password" type="password" autoComplete="new-password" required value={form.confirm}
            onChange={set('confirm')} />
          <ConsentCheckboxes accepted={accepted} marketing={marketing} onAccepted={setAccepted} onMarketing={setMarketing} />
          {mismatch && <Alert kind="error">Passwords do not match.</Alert>}
          <ErrorAlert error={error} />
          <button type="submit" className="primary" disabled={busy || !accepted}>{busy ? 'Creating…' : 'Create account'}</button>
        </form>
        <div className="links"><span>Already registered? <Link to="/login">Sign in</Link></span></div>
      </section>
    </AuthShell>
  );
}
