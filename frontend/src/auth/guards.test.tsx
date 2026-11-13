import { screen } from '@testing-library/react';
import { Route, Routes, useLocation } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import type { Me } from '../api/types';
import { makeUser, renderWithAuth, fakeAuth } from '../test/renderWithAuth';
import { Can } from './Can';
import { AuthenticatedRoute, PermissionRoute, PublicRoute, RoleRoute } from './guards';

function Where() {
  const location = useLocation();
  return <p data-testid="location">{location.pathname}</p>;
}

/** A miniature version of the app's route table. */
function renderApp(route: string, user: Me | null, status?: 'loading') {
  return renderWithAuth(
    <Routes>
      <Route element={<PublicRoute />}>
        <Route path="/login" element={<><h1>Customer login</h1><Where /></>} />
        <Route path="/admin/login" element={<><h1>Admin login</h1><Where /></>} />
      </Route>
      <Route element={<AuthenticatedRoute userType="CUSTOMER" />}>
        <Route path="/dashboard" element={<h1>Customer dashboard</h1>} />
        <Route path="/settings" element={<><h1>Settings</h1><Where /></>} />
      </Route>
      <Route path="/admin" element={<AuthenticatedRoute userType="BACK_OFFICE" />}>
        <Route path="dashboard" element={<><h1>Admin dashboard</h1><Where /></>} />
        <Route path="account" element={<><h1>Admin account</h1><Where /></>} />
        <Route path="users" element={<PermissionRoute permission="USER_VIEW"><h1>Users</h1></PermissionRoute>} />
        <Route path="reports" element={<PermissionRoute anyOf={['REPORT_VIEW', 'REPORT_EXPORT']}><h1>Reports</h1></PermissionRoute>} />
        <Route path="leads" element={<PermissionRoute allOf={['LEAD_VIEW', 'LEAD_ASSIGN']}><h1>Lead assignment</h1></PermissionRoute>} />
        <Route path="super" element={<RoleRoute anyOf={['SUPER_ADMIN']}><h1>Super area</h1></RoleRoute>} />
      </Route>
    </Routes>,
    { route, auth: fakeAuth(user, status ?? (user ? 'authenticated' : 'anonymous')) },
  );
}

const customer = makeUser();
const admin = makeUser({ userType: 'BACK_OFFICE', roles: ['ADMIN'], permissions: ['USER_VIEW', 'REPORT_EXPORT'] });
const agent = makeUser({ userType: 'BACK_OFFICE', roles: ['SALES_AGENT'], permissions: ['LEAD_VIEW'] });

describe('AuthenticatedRoute', () => {
  it('sends anonymous visitors to the login page of the area they tried to open', () => {
    renderApp('/dashboard', null);
    expect(screen.getByRole('heading', { name: 'Customer login' })).toBeInTheDocument();
  });

  it('sends anonymous visitors of /admin to the back-office login', () => {
    renderApp('/admin/users', null);
    expect(screen.getByRole('heading', { name: 'Admin login' })).toBeInTheDocument();
  });

  it('waits while the session is being restored instead of redirecting', () => {
    renderApp('/dashboard', null, 'loading');
    expect(screen.getByRole('status')).toHaveTextContent('Loading');
    expect(screen.queryByRole('heading', { name: 'Customer login' })).not.toBeInTheDocument();
  });

  it('shows 403 when a customer opens the admin area', () => {
    renderApp('/admin/dashboard', customer);
    expect(screen.getByRole('heading', { name: /403/ })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Admin dashboard' })).not.toBeInTheDocument();
  });

  it('shows 403 when an employee opens the customer area', () => {
    renderApp('/dashboard', agent);
    expect(screen.getByRole('heading', { name: /403/ })).toBeInTheDocument();
  });

  it('lets the right user type in', () => {
    renderApp('/dashboard', customer);
    expect(screen.getByRole('heading', { name: 'Customer dashboard' })).toBeInTheDocument();
  });

  it('forces a pending password change before anything else', () => {
    renderApp('/admin/users', { ...admin, forcePasswordChange: true });
    expect(screen.getByRole('heading', { name: 'Admin account' })).toBeInTheDocument();
    renderApp('/dashboard', { ...customer, forcePasswordChange: true });
    expect(screen.getAllByTestId('location').some((el) => el.textContent === '/settings')).toBe(true);
  });
});

describe('PermissionRoute and RoleRoute', () => {
  it('requires the permission', () => {
    renderApp('/admin/users', admin);
    expect(screen.getByRole('heading', { name: 'Users' })).toBeInTheDocument();
  });

  it('shows 403 without the permission', () => {
    renderApp('/admin/users', agent);
    expect(screen.getByRole('heading', { name: /403/ })).toBeInTheDocument();
  });

  it('supports anyOf and allOf', () => {
    renderApp('/admin/reports', admin);
    expect(screen.getByRole('heading', { name: 'Reports' })).toBeInTheDocument();
    renderApp('/admin/leads', agent); // has LEAD_VIEW but not LEAD_ASSIGN
    expect(screen.getAllByRole('heading', { name: /403/ }).length).toBeGreaterThan(0);
  });

  it('supports role checks', () => {
    renderApp('/admin/super', admin);
    expect(screen.getByRole('heading', { name: /403/ })).toBeInTheDocument();
  });
});

describe('PublicRoute', () => {
  it('sends signed-in users home instead of showing the login form', () => {
    renderApp('/login', customer);
    expect(screen.getByRole('heading', { name: 'Customer dashboard' })).toBeInTheDocument();
    renderApp('/admin/login', admin);
    expect(screen.getByRole('heading', { name: 'Admin dashboard' })).toBeInTheDocument();
  });
});

describe('<Can>', () => {
  it('shows children only with the permission', () => {
    renderWithAuth(
      <>
        <Can permission="USER_VIEW"><button>View users</button></Can>
        <Can permission="USER_DELETE" fallback={<span>no delete</span>}><button>Delete</button></Can>
        <Can anyOf={['X', 'REPORT_EXPORT']}><button>Export</button></Can>
        <Can allOf={['USER_VIEW', 'X']}><button>Both</button></Can>
      </>,
      { user: admin },
    );
    expect(screen.getByRole('button', { name: 'View users' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    expect(screen.getByText('no delete')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Export' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Both' })).not.toBeInTheDocument();
  });
});
