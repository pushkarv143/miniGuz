import { api } from './client';
import type {
  Address, AddressInput, AdminSession, AuditLog, AuthTokens, Branch, ConsentStatus, ConsentType, CustomerProfile,
  LoginAttempt, Me, OtpChallenge, Page, PermissionEffect, PermissionScope, PermissionView, PhoneLoginResult, PincodeDetails,
  ProfileUpdate, RecordStatus, RoleView, Session, Team, UserDetail, UserStatus, UserSummary, UserType,
} from './types';

const AUTH = '/api/v1/auth';
const ME = '/api/v1/me';
const ADMIN = '/api/v1/admin';

/** Endpoints of the IAM API. Every function returns the envelope's `data`. */
export const authApi = {
  register: (body: { firstName: string; lastName?: string; email: string; phone?: string; password: string;
    acceptTerms: boolean; marketingOptIn?: boolean }) =>
    api<string>(`${AUTH}/customer/register`, { method: 'POST', body: { ...body, channel: 'WEB' }, noRetry: true }),
  otpSend: (phone: string) => api<OtpChallenge>(`${AUTH}/otp/send`, { method: 'POST', body: { phone }, noRetry: true }),
  otpVerify: (challengeId: string, code: string, deviceName?: string) =>
    api<PhoneLoginResult>(`${AUTH}/otp/verify`, { method: 'POST', body: { challengeId, code, deviceName }, noRetry: true }),
  otpRegister: (body: { signupToken: string; firstName: string; lastName?: string; email?: string; password?: string;
    acceptTerms: boolean; marketingOptIn?: boolean; deviceName?: string }) =>
    api<AuthTokens>(`${AUTH}/otp/register`, { method: 'POST', body: { ...body, channel: 'WEB' }, noRetry: true }),
  phoneSend: (phone: string) => api<OtpChallenge>(`${AUTH}/phone/send`, { method: 'POST', body: { phone }, noRetry: true }),
  phoneVerify: (challengeId: string, code: string) =>
    api<Me>(`${AUTH}/phone/verify`, { method: 'POST', body: { challengeId, code }, noRetry: true }),
  login: (kind: 'customer' | 'backoffice', body: { email: string; password: string; deviceName?: string }) =>
    api<AuthTokens>(kind === 'customer' ? `${AUTH}/login` : `${AUTH}/backoffice/login`, { method: 'POST', body, noRetry: true }),
  me: () => api<Me>(`${AUTH}/me`),
  updateMe: (body: { firstName: string; lastName?: string | null; phone?: string | null }) =>
    api<Me>(`${AUTH}/me`, { method: 'PUT', body }),
  logout: () => api<string>(`${AUTH}/logout`, { method: 'POST', noRetry: true }),
  logoutAll: () => api<string>(`${AUTH}/logout-all`, { method: 'POST' }),
  changePassword: (body: { currentPassword: string; newPassword: string; revokeOtherSessions?: boolean }) =>
    api<string>(`${AUTH}/password/change`, { method: 'POST', body }),
  sessions: () => api<Session[]>(`${AUTH}/sessions`),
  revokeSession: (id: string) => api<string>(`${AUTH}/sessions/${id}`, { method: 'DELETE' }),
  verifyEmail: (token: string) => api<string>(`${AUTH}/email/verify`, { method: 'POST', body: { token }, noRetry: true }),
  resendVerification: (email: string) =>
    api<string>(`${AUTH}/email/resend-verification`, { method: 'POST', body: { email }, noRetry: true }),
  forgotPassword: (email: string) => api<string>(`${AUTH}/password/forgot`, { method: 'POST', body: { email }, noRetry: true }),
  resetPassword: (token: string, newPassword: string) =>
    api<string>(`${AUTH}/password/reset`, { method: 'POST', body: { token, newPassword }, noRetry: true }),
  validateInvitation: (token: string) =>
    api<{ email: string; firstName: string; lastName: string | null }>(`${AUTH}/invitation/validate`,
      { method: 'POST', body: { token }, noRetry: true }),
  acceptInvitation: (token: string, password: string) =>
    api<string>(`${AUTH}/invitation/accept`, { method: 'POST', body: { token, password }, noRetry: true }),
  googleExchange: (code: string) =>
    api<AuthTokens>(`${AUTH}/google/exchange`, { method: 'POST', body: { code, deviceName: 'Web browser' }, noRetry: true }),
  /** Full-page navigation (not fetch): Google sign-in is a browser redirect flow. */
  googleStartUrl: () => `${(import.meta.env.VITE_API_BASE_URL as string | undefined) ?? ''}${AUTH}/google`,
};

/** Indian states, districts and PIN codes (India Post directory). Public; the answers rarely change, so they are cached. */
const GEO = '/api/v1/geo';
const geoCache = new Map<string, Promise<unknown>>();
function cachedGeo<T>(path: string): Promise<T> {
  let hit = geoCache.get(path) as Promise<T> | undefined;
  if (!hit) {
    hit = api<T>(path);
    geoCache.set(path, hit);
    hit.catch(() => geoCache.delete(path)); // a failed call is retried next time
  }
  return hit;
}
export const geoApi = {
  states: () => cachedGeo<string[]>(`${GEO}/states`),
  districts: (state: string) => cachedGeo<string[]>(`${GEO}/districts?state=${encodeURIComponent(state)}`),
  pincode: (pincode: string) => cachedGeo<PincodeDetails>(`${GEO}/pincodes/${pincode}`),
};

/** The signed-in customer's own profile, addresses and consents. */
export const meApi = {
  profile: () => api<CustomerProfile>(`${ME}/profile`),
  updateProfile: (body: ProfileUpdate) => api<CustomerProfile>(`${ME}/profile`, { method: 'PUT', body }),
  addresses: () => api<Address[]>(`${ME}/addresses`),
  addAddress: (body: AddressInput) => api<Address>(`${ME}/addresses`, { method: 'POST', body }),
  updateAddress: (id: number, body: AddressInput) => api<Address>(`${ME}/addresses/${id}`, { method: 'PUT', body }),
  deleteAddress: (id: number) => api<string>(`${ME}/addresses/${id}`, { method: 'DELETE' }),
  consents: () => api<ConsentStatus[]>(`${ME}/consents`),
  decideConsent: (type: ConsentType, granted: boolean) =>
    api<ConsentStatus[]>(`${ME}/consents`, { method: 'POST', body: { type, granted } }),
};

export interface UserQuery {
  page?: number;
  size?: number;
  sort?: string;
  search?: string;
  status?: UserStatus | '';
  userType?: UserType | '';
  roleId?: number | '';
  branchId?: number | '';
}

export const adminApi = {
  users: (query: UserQuery) => api<Page<UserSummary>>(`${ADMIN}/users`, { query: { ...query } }),
  user: (id: number) => api<UserDetail>(`${ADMIN}/users/${id}`),
  createUser: (body: { firstName: string; lastName?: string; email: string; phone?: string; roleIds: number[];
    permissionIds?: number[]; branchId?: number | null; teamId?: number | null }) =>
    api<UserDetail>(`${ADMIN}/users`, { method: 'POST', body }),
  updateUser: (id: number, body: { firstName: string; lastName?: string | null; phone?: string | null;
    branchId?: number | null; teamId?: number | null }) => api<UserDetail>(`${ADMIN}/users/${id}`, { method: 'PUT', body }),
  setStatus: (id: number, action: 'activate' | 'deactivate' | 'lock' | 'unlock') =>
    api<UserSummary>(`${ADMIN}/users/${id}/${action}`, { method: 'PATCH' }),
  deleteUser: (id: number) => api<string>(`${ADMIN}/users/${id}`, { method: 'DELETE' }),
  setRoles: (id: number, roleIds: number[]) => api<UserDetail>(`${ADMIN}/users/${id}/roles`, { method: 'PUT', body: { roleIds } }),
  setPermissions: (id: number, permissions: { permissionId: number; effect: PermissionEffect; scope?: PermissionScope | null }[]) =>
    api<UserDetail>(`${ADMIN}/users/${id}/permissions`, { method: 'PUT', body: { permissions } }),
  resendInvitation: (id: number) => api<string>(`${ADMIN}/users/${id}/resend-invitation`, { method: 'POST' }),
  sendPasswordReset: (id: number) => api<string>(`${ADMIN}/users/${id}/reset-password`, { method: 'POST' }),
  forcePasswordChange: (id: number) => api<UserSummary>(`${ADMIN}/users/${id}/force-password-change`, { method: 'PATCH' }),
  userSessions: (id: number) => api<AdminSession[]>(`${ADMIN}/users/${id}/sessions`),
  revokeUserSession: (id: number, sessionId: string) =>
    api<string>(`${ADMIN}/users/${id}/sessions/${sessionId}`, { method: 'DELETE' }),
  revokeAllUserSessions: (id: number) => api<{ sessionsRevoked: number }>(`${ADMIN}/users/${id}/sessions`, { method: 'DELETE' }),
  loginHistory: (id: number, page = 0) => api<Page<LoginAttempt>>(`${ADMIN}/users/${id}/login-history`, { query: { page, size: 20 } }),

  roles: () => api<RoleView[]>(`${ADMIN}/roles`),
  role: (id: number) => api<RoleView>(`${ADMIN}/roles/${id}`),
  createRole: (body: { name: string; description?: string; userType?: UserType;
    permissions?: { permissionId: number; scope: PermissionScope }[] }) =>
    api<RoleView>(`${ADMIN}/roles`, { method: 'POST', body }),
  updateRole: (id: number, body: { name: string; description?: string | null; status: RecordStatus }) =>
    api<RoleView>(`${ADMIN}/roles/${id}`, { method: 'PUT', body }),
  deleteRole: (id: number) => api<string>(`${ADMIN}/roles/${id}`, { method: 'DELETE' }),
  setRolePermissions: (id: number, permissions: { permissionId: number; scope: PermissionScope }[]) =>
    api<RoleView>(`${ADMIN}/roles/${id}/permissions`, { method: 'PUT', body: { permissions } }),

  permissions: () => api<Record<string, PermissionView[]>>(`${ADMIN}/permissions`),
  createPermission: (body: { code: string; name: string; module: string; action: string; description?: string }) =>
    api<PermissionView>(`${ADMIN}/permissions`, { method: 'POST', body }),
  updatePermission: (id: number, body: { name: string; description?: string | null; status: RecordStatus }) =>
    api<PermissionView>(`${ADMIN}/permissions/${id}`, { method: 'PUT', body }),

  sessions: (query: { page?: number; userId?: number | ''; active?: boolean }) =>
    api<Page<AdminSession>>(`${ADMIN}/sessions`, { query: { size: 50, ...query } }),
  auditLogs: (query: { page?: number; action?: string; actorUserId?: number | ''; entityType?: string; from?: string; to?: string }) =>
    api<Page<AuditLog>>(`${ADMIN}/audit-logs`, { query: { size: 50, ...query } }),
  loginAttempts: (query: { page?: number; success?: boolean | ''; email?: string }) =>
    api<Page<LoginAttempt>>(`${ADMIN}/security/login-attempts`, { query: { size: 50, ...query } }),

  branches: () => api<Branch[]>(`${ADMIN}/branches`),
  createBranch: (body: { code: string; name: string }) => api<Branch>(`${ADMIN}/branches`, { method: 'POST', body }),
  teams: (branchId: number) => api<Team[]>(`${ADMIN}/branches/${branchId}/teams`),
  createTeam: (branchId: number, name: string) =>
    api<Team>(`${ADMIN}/branches/${branchId}/teams`, { method: 'POST', body: { name } }),
};
