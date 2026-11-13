// Shapes returned by the MiniGaj IAM API (see /v3/api-docs).

export type UserType = 'CUSTOMER' | 'BACK_OFFICE' | 'SYSTEM';
export type UserStatus = 'PENDING_INVITATION' | 'ACTIVE' | 'INACTIVE' | 'LOCKED' | 'SUSPENDED' | 'DELETED';
export type PermissionScope = 'OWN' | 'TEAM' | 'BRANCH' | 'ALL';
export type PermissionEffect = 'ALLOW' | 'DENY';
export type RecordStatus = 'ACTIVE' | 'INACTIVE';

export interface ApiEnvelope<T> {
  success: boolean;
  message?: string;
  data?: T;
  error?: { code: string; message: string; details?: unknown };
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface Me {
  id: number;
  firstName: string;
  lastName: string | null;
  email: string | null;
  phone: string | null;
  userType: UserType;
  status: UserStatus;
  emailVerified: boolean;
  phoneVerified: boolean;
  forcePasswordChange: boolean;
  lastLoginAt: string | null;
  roles: string[];
  permissions: string[];
  scopes: Record<string, PermissionScope>;
}

export interface AuthTokens {
  accessToken: string;
  refreshToken?: string | null;
  tokenType: string;
  expiresIn: number;
  sessionId: string;
}

export interface Session {
  id: string;
  deviceName: string | null;
  browser: string | null;
  operatingSystem: string | null;
  ipAddress: string | null;
  loginMethod: 'PASSWORD' | 'GOOGLE' | 'OTP' | 'DEVICE_PIN';
  createdAt: string;
  lastUsedAt: string;
  expiresAt: string;
  current: boolean;
}

export interface UserSummary {
  id: number;
  firstName: string;
  lastName: string | null;
  email: string;
  phone: string | null;
  userType: UserType;
  status: UserStatus;
  emailVerified: boolean;
  temporarilyLocked: boolean;
  roles: string[];
  branchId: number | null;
  teamId: number | null;
  lastLoginAt: string | null;
  createdAt: string;
}

export interface UserDetail {
  user: UserSummary;
  forcePasswordChange: boolean;
  failedLoginAttempts: number;
  lockedUntil: string | null;
  roles: { id: number; name: string }[];
  overrides: { permissionId: number; code: string; effect: PermissionEffect; scope: PermissionScope | null }[];
  effectivePermissions: string[];
  scopes: Record<string, PermissionScope>;
}

export interface RoleView {
  id: number;
  name: string;
  description: string | null;
  userType: UserType;
  status: RecordStatus;
  systemRole: boolean;
  privileged: boolean;
  userCount: number;
  permissions: { permissionId: number; code: string; module: string; scope: PermissionScope }[];
  createdAt: string;
  updatedAt: string;
}

export interface PermissionView {
  id: number;
  code: string;
  name: string;
  module: string;
  action: string;
  description: string | null;
  status: RecordStatus;
}

export interface AdminSession {
  id: string;
  userId: number;
  userEmail: string;
  deviceName: string | null;
  ipAddress: string | null;
  userAgent: string | null;
  loginMethod: string;
  createdAt: string;
  lastUsedAt: string;
  expiresAt: string;
  revokedAt: string | null;
  revokeReason: string | null;
  active: boolean;
}

export interface AuditLog {
  id: number;
  actorUserId: number | null;
  action: string;
  entityType: string | null;
  entityId: string | null;
  oldValue: unknown;
  newValue: unknown;
  ipAddress: string | null;
  userAgent: string | null;
  createdAt: string;
}

export interface LoginAttempt {
  id: number;
  userId: number | null;
  email: string | null;
  loginMethod: string;
  success: boolean;
  failureReason: string | null;
  ipAddress: string | null;
  createdAt: string;
}

export interface Branch {
  id: number;
  code: string;
  name: string;
  status: string;
}

export interface Team {
  id: number;
  branchId: number;
  name: string;
  status: string;
}

// --- Phone sign-in (phase 11) ----------------------------------------------

export interface OtpChallenge {
  challengeId: string;
  maskedPhone: string;
  expiresInSeconds: number;
}

export interface PhoneLoginResult {
  status: 'LOGGED_IN' | 'SIGNUP_REQUIRED';
  tokens?: AuthTokens;
  signupToken?: string;
  signupExpiresInSeconds?: number;
  maskedPhone: string;
}

// --- Customer profile (phase 11) -------------------------------------------

export type Gender = 'MALE' | 'FEMALE' | 'OTHER';
export type MaritalStatus = 'SINGLE' | 'MARRIED' | 'DIVORCED' | 'WIDOWED';
export type CustomerIntent = 'BUYER' | 'SELLER' | 'BOTH';
export type PlotType = 'RESIDENTIAL' | 'COMMERCIAL' | 'AGRICULTURAL' | 'INDUSTRIAL';
export type AddressType = 'HOME' | 'OFFICE' | 'KYC' | 'OTHER';
export type ConsentType = 'TERMS' | 'PRIVACY' | 'MARKETING';

export interface CustomerProfile {
  userId: number;
  firstName: string;
  lastName?: string;
  email?: string;
  emailVerified: boolean;
  phone?: string;
  phoneVerified: boolean;
  dateOfBirth?: string;
  gender?: Gender;
  maritalStatus?: MaritalStatus;
  occupation?: string;
  whatsappNo?: string;
  alternateNo?: string;
  preferredLanguage: string;
  intent?: CustomerIntent;
  signupChannel: 'WEB' | 'APP' | 'ADMIN_PANEL';
  budgetMin?: number;
  budgetMax?: number;
  investmentCategories: PlotType[];
  preferredMarkets: string[];
  updatedAt?: string;
}

export interface ProfileUpdate {
  dateOfBirth?: string | null;
  gender?: Gender | null;
  maritalStatus?: MaritalStatus | null;
  occupation?: string | null;
  whatsappNo?: string | null;
  alternateNo?: string | null;
  preferredLanguage?: string | null;
  intent?: CustomerIntent | null;
  budgetMin?: number | null;
  budgetMax?: number | null;
  investmentCategories?: PlotType[];
  preferredMarkets?: string[];
}

export interface Address {
  id: number;
  type: AddressType;
  line1: string;
  line2?: string;
  village?: string;
  tehsil?: string;
  city?: string;
  district?: string;
  state: string;
  country: string;
  postalCode?: string;
  landmark?: string;
  latitude?: number;
  longitude?: number;
  primary: boolean;
}

export type AddressInput = Omit<Address, 'id' | 'primary' | 'country'> & { country?: string; primary?: boolean };

export interface ConsentStatus {
  type: ConsentType;
  granted: boolean;
  acceptedVersion?: string;
  currentVersion: string;
  upToDate: boolean;
  decidedAt?: string;
}

/** One India Post office: a locality a PIN code serves. */
export interface PostOffice {
  name: string;
  officeType: 'HO' | 'PO' | 'BO';
  delivery: boolean;
  district: string;
  state: string;
  latitude?: number;
  longitude?: number;
}

/** A PIN code from the India Post directory; most lie in one district, a few cross a district or state line. */
export interface PincodeDetails {
  pincode: string;
  state: string;
  district: string;
  states: string[];
  districts: string[];
  offices: PostOffice[];
}
