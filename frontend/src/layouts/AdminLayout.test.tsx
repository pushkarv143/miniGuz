import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { makeUser, renderWithAuth } from '../test/renderWithAuth';
import { AdminLayout } from './AdminLayout';

describe('AdminLayout menu', () => {
  it('shows only the sections the user holds permissions for', () => {
    renderWithAuth(<AdminLayout />, {
      route: '/admin/dashboard',
      user: makeUser({ userType: 'BACK_OFFICE', roles: ['SALES_AGENT'], permissions: ['PROPERTY_VIEW', 'LEAD_VIEW', 'AGENT_VIEW'] }),
    });
    expect(screen.getByRole('link', { name: 'Dashboard' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Leads' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Agents' })).toBeInTheDocument();
    // Verifying and listing plots is for reviewers (PROPERTY_APPROVE), not agents.
    expect(screen.queryByRole('link', { name: 'Properties' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Payments' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'User Management' })).not.toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Administration' })).not.toBeInTheDocument();
  });

  it('shows the administration section to admins', () => {
    renderWithAuth(<AdminLayout />, {
      route: '/admin/dashboard',
      user: makeUser({ userType: 'BACK_OFFICE', roles: ['ADMIN'], permissions: ['USER_VIEW', 'ROLE_VIEW', 'AUDIT_LOG_VIEW'] }),
    });
    expect(screen.getByRole('link', { name: 'User Management' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Roles' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Audit Logs' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Sessions' })).not.toBeInTheDocument();
  });
});
