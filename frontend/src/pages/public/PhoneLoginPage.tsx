import { useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { authApi } from '../../api/endpoints';
import type { OtpChallenge } from '../../api/types';
import { browserName, useAuth } from '../../auth/AuthContext';
import { homePathFor } from '../../auth/permissions';
import { AuthShell } from '../../components/AuthShell';
import { Alert, ErrorAlert, Field } from '../../components/ui';
import { useAction } from '../../hooks/useApiData';

type Step = { kind: 'phone' } | { kind: 'code'; challenge: OtpChallenge } | { kind: 'signup'; signupToken: string; maskedPhone: string };

/** "Ravi Kumar Sharma" -> first name "Ravi", last name "Kumar Sharma". */
export function splitName(fullName: string): { firstName: string; lastName?: string } {
  const [firstName, ...rest] = fullName.trim().split(/\s+/);
  return { firstName, lastName: rest.length ? rest.join(' ') : undefined };
}

/**
 * The customer way in: phone -> one-time code -> signed in. A number without an
 * account is asked only for a name, so new and existing customers use the same
 * flow (and the page never reveals which numbers are registered). The terms are
 * accepted by continuing past the first step, as the notice there says.
 */
export function PhoneLoginPage() {
  const { loginWithTokens } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const from = (location.state as { from?: string } | null)?.from;
  const [step, setStep] = useState<Step>({ kind: 'phone' });
  const [phone, setPhone] = useState('');
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const { busy, error, run, setError } = useAction();

  async function sendCode(event?: FormEvent) {
    event?.preventDefault();
    const challenge = await run(() => authApi.otpSend(phone));
    if (challenge) {
      setCode('');
      setStep({ kind: 'code', challenge });
    }
  }

  async function verify(event: FormEvent) {
    event.preventDefault();
    if (step.kind !== 'code') return;
    const result = await run(() => authApi.otpVerify(step.challenge.challengeId, code, browserName()));
    if (!result) return;
    if (result.status === 'LOGGED_IN' && result.tokens) {
      const user = await loginWithTokens(result.tokens);
      navigate(from && user.userType === 'CUSTOMER' ? from : homePathFor(user), { replace: true });
    } else if (result.signupToken) {
      setStep({ kind: 'signup', signupToken: result.signupToken, maskedPhone: result.maskedPhone });
    }
  }

  async function register(event: FormEvent) {
    event.preventDefault();
    if (step.kind !== 'signup') return;
    const tokens = await run(() => authApi.otpRegister({
      signupToken: step.signupToken, ...splitName(name), acceptTerms: true, marketingOptIn: false, deviceName: browserName(),
    }));
    if (tokens) {
      const user = await loginWithTokens(tokens);
      navigate(from ?? homePathFor(user), { replace: true });
    }
  }

  return (
    <AuthShell>
      <section className="auth-card">
        <h1>{step.kind === 'signup' ? 'What should we call you?' : 'Login or sign up'}</h1>
        {step.kind === 'phone' && <p className="muted">Enter your mobile number — we’ll text you a code. No password needed.</p>}

        {step.kind === 'phone' && (
          <form onSubmit={sendCode}>
            <Field label="Mobile number" type="tel" autoComplete="tel" required placeholder="98765 43210" value={phone}
              onChange={(e) => setPhone(e.target.value)} />
            <ErrorAlert error={error} />
            <button type="submit" className="primary" disabled={busy}>{busy ? 'Sending…' : 'Send code'}</button>
            <p className="muted small" style={{ marginTop: '0.6rem' }}>
              By continuing you accept the Terms of Use and the Privacy Policy.
            </p>
          </form>
        )}

        {step.kind === 'code' && (
          <form onSubmit={verify}>
            <Alert kind="info">Code sent to {step.challenge.maskedPhone}.</Alert>
            <Field label="Code" inputMode="numeric" autoComplete="one-time-code" required maxLength={8} value={code}
              onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))} />
            <ErrorAlert error={error} />
            <button type="submit" className="primary" disabled={busy || code.length < 4}>{busy ? 'Checking…' : 'Continue'}</button>
            <p className="links" style={{ flexDirection: 'row', gap: '0.75rem' }}>
              <button type="button" className="link" disabled={busy} onClick={() => void sendCode()}>Send a new code</button>
              <button type="button" className="link" onClick={() => { setError(null); setStep({ kind: 'phone' }); }}>
                Change number
              </button>
            </p>
          </form>
        )}

        {step.kind === 'signup' && (
          <form onSubmit={register}>
            <Alert kind="success">{step.maskedPhone} is verified.</Alert>
            <Field label="Your name" autoComplete="name" required maxLength={100} value={name}
              onChange={(e) => setName(e.target.value)} />
            <ErrorAlert error={error} />
            <button type="submit" className="primary" disabled={busy || !name.trim()}>{busy ? 'Creating…' : 'Continue'}</button>
          </form>
        )}

        {step.kind === 'phone' && (
          <div className="links"><Link to="/login/email" state={location.state}>Have a password? Sign in with email</Link></div>
        )}
      </section>
    </AuthShell>
  );
}
