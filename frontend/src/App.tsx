import { Navigate, Route, Routes, useParams } from 'react-router-dom';
import { AuthenticatedRoute, PermissionRoute, PublicRoute } from './auth/guards';
import { NotFoundPage } from './components/ErrorPages';
import { Toaster } from './components/ui';
import { AdminLayout } from './layouts/AdminLayout';
import { CustomerLayout } from './layouts/CustomerLayout';
import { PublicLayout } from './layouts/PublicLayout';
import { AdminAccountPage, AdminSettingsPage } from './pages/admin/AdminMiscPages';
import { PermissionsPage } from './pages/admin/PermissionsPage';
import { RoleDetailPage, RolesPage } from './pages/admin/RolesPages';
import { AuditLogsPage, SessionsPage } from './pages/admin/SecurityPages';
import { UserDetailPage } from './pages/admin/UserDetailPage';
import { UsersPage } from './pages/admin/UsersPage';
import { CustomerDashboardPage, CustomerSettingsPage, ProfilePage } from './pages/customer/CustomerPages';
import {
  BookingDetailPage, BookingsPage, CarePage, EnquiriesPage, FavoritesPage, MyPlotDetailPage, MyPlotsPage, PortfolioPage,
  RewardsPage,
} from './pages/customer/MarketplacePages';
import { OfficeCarePage, OfficeRewardsPage, ResalePage } from './pages/office/AfterSalePages';
import { AgentsPage } from './pages/office/AgentsPage';
import { BookingDeskPage, NewBookingPage, OfficeBookingsPage } from './pages/office/BookingsPages';
import { CustomerDetailPage, CustomersPage } from './pages/office/CustomersPages';
import { OfficeDashboardPage } from './pages/office/DashboardPage';
import { CommissionsPage, LedgerPage, PaymentsPage, RefundsPage } from './pages/office/FinancePages';
import { LeadsPage } from './pages/office/LeadsPage';
import { ListingManagePage, ListingsPage } from './pages/office/ListingsPages';
import { NewPlotPage, PlotWorkspacePage, PlotsPage } from './pages/office/PlotsPages';
import { ReportsPage } from './pages/office/ReportsPage';
import { VerificationQueuePage } from './pages/office/VerificationPage';
import { ActivateAccountPage } from './pages/public/ActivateAccountPage';
import { GoogleCallbackPage } from './pages/public/GoogleCallbackPage';
import { HomePage } from './pages/public/HomePage';
import { ListingPage } from './pages/public/ListingPage';
import { LoginPage } from './pages/public/LoginPage';
import { ForgotPasswordPage, ResetPasswordPage } from './pages/public/PasswordPages';
import { PhoneLoginPage } from './pages/public/PhoneLoginPage';
import { SearchPage } from './pages/public/SearchPage';
import { PropertyCareInfoPage, SellPage } from './pages/public/SellPage';
import { VerifyEmailPage } from './pages/public/VerifyEmailPage';

const guarded = (element: JSX.Element, permission: string) => (
  <PermissionRoute permission={permission}>{element}</PermissionRoute>
);
const anyOf = (element: JSX.Element, permissions: string[]) => (
  <PermissionRoute anyOf={permissions}>{element}</PermissionRoute>
);

/** Old customer links (/properties/:id) now live on the public site. */
function LegacyListingRedirect() {
  const { id } = useParams();
  return <Navigate to={`/plots/${id}`} replace />;
}

export function AppRoutes() {
  return (
    <>
      <Routes>
        {/* Public website: anyone can browse verified plots. */}
        <Route element={<PublicLayout />}>
          <Route path="/" element={<HomePage />} />
          <Route path="/plots" element={<SearchPage />} />
          <Route path="/plots/:id" element={<ListingPage />} />
          <Route path="/sell" element={<SellPage />} />
          <Route path="/property-care" element={<PropertyCareInfoPage />} />
        </Route>

        {/* Sign-in / sign-up: signed-in users are sent home. */}
        <Route element={<PublicRoute />}>
          <Route path="/login" element={<PhoneLoginPage />} />
          <Route path="/login/email" element={<LoginPage area="customer" />} />
          <Route path="/login/phone" element={<Navigate to="/login" replace />} />
          <Route path="/register" element={<Navigate to="/login" replace />} />
          <Route path="/forgot-password" element={<ForgotPasswordPage area="customer" />} />
          <Route path="/admin/login" element={<LoginPage area="admin" />} />
          <Route path="/admin/forgot-password" element={<ForgotPasswordPage area="admin" />} />
        </Route>

        {/* Emailed links and the Google redirect work whether or not someone is signed in. */}
        <Route path="/verify-email" element={<VerifyEmailPage />} />
        <Route path="/reset-password" element={<ResetPasswordPage area="customer" />} />
        <Route path="/auth/google" element={<GoogleCallbackPage />} />
        <Route path="/admin/reset-password" element={<ResetPasswordPage area="admin" />} />
        <Route path="/admin/activate-account" element={<ActivateAccountPage />} />
        <Route path="/activate-account" element={<ActivateAccountPage />} />

        {/* Customer area */}
        <Route element={<AuthenticatedRoute userType="CUSTOMER" />}>
          <Route element={<CustomerLayout />}>
            <Route path="/dashboard" element={<CustomerDashboardPage />} />
            <Route path="/properties" element={<Navigate to="/plots" replace />} />
            <Route path="/properties/:id" element={<LegacyListingRedirect />} />
            <Route path="/favorites" element={guarded(<FavoritesPage />, 'PROPERTY_FAVORITE')} />
            <Route path="/enquiries" element={guarded(<EnquiriesPage />, 'PROPERTY_INQUIRY_VIEW_OWN')} />
            <Route path="/bookings" element={guarded(<BookingsPage />, 'BOOKING_VIEW')} />
            <Route path="/bookings/:id" element={guarded(<BookingDetailPage />, 'BOOKING_VIEW')} />
            <Route path="/my-plots" element={guarded(<MyPlotsPage />, 'PROPERTY_CREATE')} />
            <Route path="/my-plots/:id" element={guarded(<MyPlotDetailPage />, 'PROPERTY_UPDATE')} />
            <Route path="/portfolio" element={<PortfolioPage />} />
            <Route path="/care" element={guarded(<CarePage />, 'CARE_VIEW')} />
            <Route path="/rewards" element={<RewardsPage />} />
            <Route path="/profile" element={<ProfilePage />} />
            <Route path="/settings" element={<CustomerSettingsPage />} />
          </Route>
        </Route>

        {/* Office (back office): each page requires the permission its API requires. */}
        <Route path="/admin" element={<AuthenticatedRoute userType="BACK_OFFICE" />}>
          <Route element={<AdminLayout />}>
            <Route index element={<Navigate to="/admin/dashboard" replace />} />
            <Route path="dashboard" element={<OfficeDashboardPage />} />
            <Route path="account" element={<AdminAccountPage />} />
            <Route path="reports" element={guarded(<ReportsPage />, 'REPORT_VIEW')} />

            <Route path="customers" element={anyOf(<CustomersPage />, ['CUSTOMER_VIEW', 'CUSTOMER_CREATE'])} />
            <Route path="customers/:id" element={guarded(<CustomerDetailPage />, 'CUSTOMER_VIEW')} />
            <Route path="plots" element={anyOf(<PlotsPage />, ['PROPERTY_CREATE', 'PROPERTY_UPDATE'])} />
            <Route path="plots/new" element={guarded(<NewPlotPage />, 'PROPERTY_CREATE')} />
            <Route path="plots/:id" element={anyOf(<PlotWorkspacePage />, ['PROPERTY_UPDATE', 'PROPERTY_APPROVE'])} />
            <Route path="verification" element={guarded(<VerificationQueuePage />, 'PROPERTY_APPROVE')} />
            <Route path="listings" element={guarded(<ListingsPage />, 'PROPERTY_APPROVE')} />
            <Route path="listings/:id" element={guarded(<ListingManagePage />, 'PROPERTY_APPROVE')} />

            <Route path="leads" element={guarded(<LeadsPage />, 'LEAD_VIEW')} />
            <Route path="bookings" element={guarded(<OfficeBookingsPage />, 'BOOKING_VIEW')} />
            <Route path="bookings/new" element={guarded(<NewBookingPage />, 'BOOKING_CREATE')} />
            <Route path="bookings/:id" element={guarded(<BookingDeskPage />, 'BOOKING_VIEW')} />
            <Route path="agents" element={guarded(<AgentsPage />, 'AGENT_VIEW')} />

            <Route path="payments" element={guarded(<PaymentsPage />, 'PAYMENT_VIEW')} />
            <Route path="refunds" element={guarded(<RefundsPage />, 'PAYMENT_REFUND')} />
            <Route path="commissions" element={guarded(<CommissionsPage />, 'COMMISSION_VIEW')} />
            <Route path="ledger" element={guarded(<LedgerPage />, 'REPORT_VIEW')} />

            <Route path="care" element={guarded(<OfficeCarePage />, 'CARE_VIEW')} />
            <Route path="resale" element={guarded(<ResalePage />, 'PORTFOLIO_VALUE')} />
            <Route path="rewards" element={guarded(<OfficeRewardsPage />, 'REWARD_MANAGE')} />

            <Route path="users" element={guarded(<UsersPage />, 'USER_VIEW')} />
            <Route path="users/:id" element={guarded(<UserDetailPage />, 'USER_VIEW')} />
            <Route path="roles" element={guarded(<RolesPage />, 'ROLE_VIEW')} />
            <Route path="roles/:id" element={guarded(<RoleDetailPage />, 'ROLE_VIEW')} />
            <Route path="permissions" element={guarded(<PermissionsPage />, 'PERMISSION_VIEW')} />
            <Route path="sessions" element={guarded(<SessionsPage />, 'USER_SESSION_VIEW')} />
            <Route path="audit-logs" element={guarded(<AuditLogsPage />, 'AUDIT_LOG_VIEW')} />
            <Route path="settings" element={anyOf(<AdminSettingsPage />, ['SETTINGS_VIEW', 'SETTINGS_UPDATE'])} />
          </Route>
        </Route>

        <Route path="*" element={<NotFoundPage />} />
      </Routes>
      <Toaster />
    </>
  );
}
