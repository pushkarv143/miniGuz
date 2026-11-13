import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { authApi } from '../../api/endpoints';
import type { AuthTokens } from '../../api/types';
import { fakeAuth, makeUser, renderWithAuth } from '../../test/renderWithAuth';
import { PhoneLoginPage, splitName } from './PhoneLoginPage';

const TOKENS: AuthTokens = { accessToken: 'access', tokenType: 'Bearer', expiresIn: 900, sessionId: 's1' };
const CHALLENGE = { challengeId: 'c1', maskedPhone: '+91******3210', expiresInSeconds: 300 };

function renderPage() {
  const loginWithTokens = vi.fn().mockResolvedValue(makeUser());
  renderWithAuth(
    <Routes>
      <Route path="/login" element={<PhoneLoginPage />} />
      <Route path="/dashboard" element={<h1>Customer dashboard</h1>} />
    </Routes>,
    { route: '/login', auth: { ...fakeAuth(null), loginWithTokens } },
  );
  return loginWithTokens;
}

async function enterPhoneAndCode() {
  await userEvent.type(screen.getByLabelText(/^Mobile number/), '98765 43210');
  await userEvent.click(screen.getByRole('button', { name: 'Send code' }));
  expect(await screen.findByText('Code sent to +91******3210.')).toBeInTheDocument();
  await userEvent.type(screen.getByLabelText(/^Code/), '123456');
  await userEvent.click(screen.getByRole('button', { name: 'Continue' }));
}

describe('PhoneLoginPage', () => {
  afterEach(() => vi.restoreAllMocks());

  it('signs a known number straight in', async () => {
    vi.spyOn(authApi, 'otpSend').mockResolvedValue(CHALLENGE);
    const verify = vi.spyOn(authApi, 'otpVerify')
      .mockResolvedValue({ status: 'LOGGED_IN', tokens: TOKENS, maskedPhone: CHALLENGE.maskedPhone });
    const loginWithTokens = renderPage();

    await enterPhoneAndCode();

    expect(verify).toHaveBeenCalledWith('c1', '123456', expect.any(String));
    expect(loginWithTokens).toHaveBeenCalledWith(TOKENS);
    expect(await screen.findByRole('heading', { name: 'Customer dashboard' })).toBeInTheDocument();
  });

  it('asks a new number only for a name before creating the account', async () => {
    vi.spyOn(authApi, 'otpSend').mockResolvedValue(CHALLENGE);
    vi.spyOn(authApi, 'otpVerify').mockResolvedValue({
      status: 'SIGNUP_REQUIRED', signupToken: 'signup-token', signupExpiresInSeconds: 900, maskedPhone: CHALLENGE.maskedPhone,
    });
    const register = vi.spyOn(authApi, 'otpRegister').mockResolvedValue(TOKENS);
    const loginWithTokens = renderPage();

    await enterPhoneAndCode();
    expect(await screen.findByRole('heading', { name: 'What should we call you?' })).toBeInTheDocument();
    const next = screen.getByRole('button', { name: 'Continue' });
    expect(next).toBeDisabled();
    await userEvent.type(screen.getByLabelText(/^Your name/), 'Ravi Kumar Sharma');
    await userEvent.click(next);

    expect(register).toHaveBeenCalledWith(expect.objectContaining({
      signupToken: 'signup-token', firstName: 'Ravi', lastName: 'Kumar Sharma', acceptTerms: true, marketingOptIn: false,
    }));
    expect(loginWithTokens).toHaveBeenCalledWith(TOKENS);
    expect(await screen.findByRole('heading', { name: 'Customer dashboard' })).toBeInTheDocument();
  });
});

describe('splitName', () => {
  it('keeps the first word as the first name and the rest as the last name', () => {
    expect(splitName('  Ravi  ')).toEqual({ firstName: 'Ravi', lastName: undefined });
    expect(splitName('Ravi   Kumar Sharma')).toEqual({ firstName: 'Ravi', lastName: 'Kumar Sharma' });
  });
});
