import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../api/client';
import { fakeAuth, makeUser, renderWithAuth } from '../../test/renderWithAuth';
import { LoginPage } from './LoginPage';

function renderLogin(area: 'customer' | 'admin', login: ReturnType<typeof vi.fn>) {
  const auth = { ...fakeAuth(null), login };
  return renderWithAuth(
    <Routes>
      <Route path="/login" element={<LoginPage area="customer" />} />
      <Route path="/admin/login" element={<LoginPage area="admin" />} />
      <Route path="/dashboard" element={<h1>Customer dashboard</h1>} />
      <Route path="/admin/dashboard" element={<h1>Admin dashboard</h1>} />
    </Routes>,
    { route: area === 'admin' ? '/admin/login' : '/login', auth },
  );
}

async function submit(email: string, password: string) {
  await userEvent.type(screen.getByLabelText(/^Email/), email);
  await userEvent.type(screen.getByLabelText(/^Password/), password);
  await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
}

describe('LoginPage', () => {
  it('signs customers in through the customer endpoint and goes to their dashboard', async () => {
    const login = vi.fn().mockResolvedValue(makeUser());
    renderLogin('customer', login);
    await submit('john@example.com', 'StrongPassword@123');
    expect(login).toHaveBeenCalledWith('customer', 'john@example.com', 'StrongPassword@123');
    expect(await screen.findByRole('heading', { name: 'Customer dashboard' })).toBeInTheDocument();
  });

  it('uses the back-office endpoint on the admin page and offers no Google sign-in', async () => {
    const login = vi.fn().mockResolvedValue(makeUser({ userType: 'BACK_OFFICE', roles: ['ADMIN'] }));
    renderLogin('admin', login);
    expect(screen.queryByText('Continue with Google')).not.toBeInTheDocument();
    await submit('admin@company.com', 'StrongPassword@123');
    expect(login).toHaveBeenCalledWith('backoffice', 'admin@company.com', 'StrongPassword@123');
    expect(await screen.findByRole('heading', { name: 'Admin dashboard' })).toBeInTheDocument();
  });

  it('shows the server message on failure and offers verification when needed', async () => {
    const login = vi.fn()
      .mockRejectedValueOnce(new ApiError(401, 'INVALID_CREDENTIALS', 'Invalid email or password'))
      .mockRejectedValueOnce(new ApiError(403, 'EMAIL_NOT_VERIFIED', 'Email address is not verified'));
    renderLogin('customer', login);
    await submit('john@example.com', 'wrong');
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByText('Resend the verification email')).toBeInTheDocument();
  });
});
