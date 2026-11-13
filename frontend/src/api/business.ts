import { api } from './client';
import type { Address, AddressInput, Gender, MaritalStatus, Page } from './types';

/* Types and endpoints of the business modules (plots, listings, bookings, payments,
   agents, customers, care, portfolio, rewards). Every function returns the envelope's `data`. */

export type PlotStatus = 'DRAFT' | 'KYC_SUBMITTED' | 'VERIFIED' | 'REJECTED' | 'LISTED' | 'SOLD' | 'WITHDRAWN';
export type PlotKind = 'RESIDENTIAL' | 'COMMERCIAL' | 'AGRICULTURAL' | 'INDUSTRIAL';
export type AreaUnit = 'SQ_METER' | 'SQ_FT' | 'GAJ' | 'ACRE' | 'HECTARE' | 'BIGHA';
export type DocumentType = 'SALE_DEED' | 'REGISTRY' | 'MUTATION_CERTIFICATE' | 'TAX_RECEIPT' | 'IDENTITY_PROOF'
  | 'ADDRESS_PROOF' | 'ENCUMBRANCE_CERTIFICATE' | 'NOC' | 'POWER_OF_ATTORNEY' | 'OTHER';
export type IdKind = 'AADHAAR' | 'PAN' | 'PASSPORT' | 'VOTER_ID' | 'DRIVING_LICENCE';
export type CheckResult = 'PASS' | 'FAIL' | 'NOT_APPLICABLE';

export const PLOT_KINDS: PlotKind[] = ['RESIDENTIAL', 'COMMERCIAL', 'AGRICULTURAL', 'INDUSTRIAL'];
export const AREA_UNITS: AreaUnit[] = ['GAJ', 'SQ_FT', 'SQ_METER', 'ACRE', 'BIGHA', 'HECTARE'];
export const REQUIRED_DOCUMENTS: DocumentType[] = ['SALE_DEED', 'REGISTRY', 'IDENTITY_PROOF', 'ADDRESS_PROOF'];
export const DOCUMENT_TYPES: DocumentType[] = ['SALE_DEED', 'REGISTRY', 'IDENTITY_PROOF', 'ADDRESS_PROOF',
  'MUTATION_CERTIFICATE', 'TAX_RECEIPT', 'ENCUMBRANCE_CERTIFICATE', 'NOC', 'POWER_OF_ATTORNEY', 'OTHER'];
export const ID_KINDS: IdKind[] = ['AADHAAR', 'PAN', 'PASSPORT', 'VOTER_ID', 'DRIVING_LICENCE'];

export interface PlotSummary {
  id: string; plotCode: string; status: PlotStatus; title?: string; plotType: PlotKind; area: number;
  areaUnit: AreaUnit; areaSqM: number; village?: string; district?: string; state: string; askingPrice?: number;
  ownerUserId: number; registeredByUserId?: number; onboardType: 'ONLINE' | 'ASSISTED'; createdAt: string;
  /** Last submission for verification (the review queue's order). */
  kycSubmittedAt?: string;
  /** Routing; both missing = not routed to any branch yet (online registration). */
  teamId?: number; branchId?: number;
}
export interface PlotDocument {
  id: number; type: DocumentType; fileName?: string; contentType: string; sizeBytes: number;
  idDocumentKind?: IdKind; idNumberMasked?: string; status: 'PENDING' | 'ACCEPTED' | 'REJECTED'; reviewNote?: string;
  reviewedAt?: string; createdAt?: string;
}
export interface PlotMedia {
  id: number; kind: 'IMAGE' | 'VIDEO'; contentType?: string; category?: string; caption?: string; cover: boolean;
  sortOrder?: number; createdAt?: string;
}
export interface PlotCheck {
  code: string; label: string; mandatory: boolean; result?: CheckResult; note?: string; checkedBy?: number; checkedAt?: string;
}
export interface CheckDefinition { code: string; label: string; mandatory: boolean; canBeNotApplicable: boolean }
export interface PlotDetail {
  summary: PlotSummary; description?: string; shape?: string; facing?: string; cornerPlot: boolean; roadWidthFt?: number;
  addressLine?: string; tehsil?: string; country?: string; postalCode?: string; landmark?: string;
  latitude?: number; longitude?: number; khasraNumber?: string; khataNumber?: string; surveyNumber?: string;
  plotNumber?: string; registryNumber?: string; marketValue?: number; governmentRate?: number; teamId?: number;
  branchId?: number; kycSubmittedAt?: string; verifiedAt?: string; rejectionReason?: string;
  missingDocuments: DocumentType[]; documents: PlotDocument[]; media: PlotMedia[]; checks: PlotCheck[];
  history: { from?: PlotStatus; to: PlotStatus; changedBy?: number; reason?: string; at: string }[];
}
export interface PlotInput {
  title?: string; description?: string; plotType: PlotKind; area: number; areaUnit: AreaUnit; shape?: string;
  facing?: string; cornerPlot?: boolean; roadWidthFt?: number; addressLine?: string; village?: string; tehsil?: string;
  district?: string; state: string; postalCode?: string; landmark?: string; latitude?: number; longitude?: number;
  khasraNumber?: string; khataNumber?: string; surveyNumber?: string; plotNumber?: string; registryNumber?: string;
  askingPrice?: number; marketValue?: number; governmentRate?: number;
}

export type UnitStatus = 'AVAILABLE' | 'HELD' | 'BOOKED' | 'SOLD';
export interface Unit { id: number; unitNo: number; label: string; areaSqM: number; price: number; status: UnitStatus }
export type ListingStatus = 'DRAFT' | 'PUBLISHED' | 'PAUSED' | 'SOLD_OUT' | 'CLOSED';
export interface Listing {
  id: string; listingCode: string; status: ListingStatus | string; saleMode: 'WHOLE' | 'SHARED'; title: string;
  description?: string; plotType: PlotKind; areaSqM: number; village?: string; district?: string; state: string;
  approxLatitude?: number; approxLongitude?: number; currency?: string; tokenPercent: number;
  priceFrom?: number; priceTo?: number; unitsTotal: number; unitsAvailable: number; coverMediaId?: number;
  mediaIds: number[]; units: Unit[]; distanceKm?: number; publishedAt?: string;
  /** Signed-in customers only: whether it is in their saved listings. */
  favorite?: boolean;
}
export interface ManagedListing {
  listing: Listing; plotId: string; plotCode: string; sellerUserId: number; agentUserId?: number; teamId?: number;
  branchId?: number; createdAt?: string;
}
export type LeadStatus = 'NEW' | 'CONTACTED' | 'CLOSED';
export interface Inquiry {
  id: number; listingId: string; listingCode: string; listingTitle: string; customerUserId?: number;
  customerName?: string; customerPhone?: string; message: string; status: LeadStatus; assignedToUserId?: number;
  createdAt: string;
}
export interface ListingSearch {
  q?: string; plotType?: string; state?: string; district?: string; minPrice?: number | string; maxPrice?: number | string;
  minAreaSqM?: number | string; maxAreaSqM?: number | string; saleMode?: string; sort?: string; page?: number; size?: number;
  lat?: number; lng?: number; radiusKm?: number;
}

export type BookingStatus = 'HELD' | 'BOOKED' | 'PAID' | 'REGISTERED' | 'CANCELLED' | 'EXPIRED';
export interface BookingEvent {
  type: string; from?: BookingStatus; to?: BookingStatus; amount?: number; actorUserId?: number; note?: string; at: string;
}
export interface Booking {
  id: string; bookingNo: string; status: BookingStatus; listingId: string; listingCode: string; listingTitle: string;
  unitId?: number; unitNo?: number; unitLabel: string; unitAreaSqM: number; unitPrice: number; tokenAmount: number;
  amountPaid: number; balanceDue: number; currency?: string; buyerUserId?: number; agentUserId?: number;
  holdExpiresAt?: string; bookedAt?: string; paidAt?: string; registeredAt?: string; registryNumber?: string;
  registryDate?: string; cancelReason?: string; createdAt: string;
  location?: { plotCode: string; village?: string; district?: string; state: string; latitude?: number; longitude?: number };
  events?: BookingEvent[];
}
export type PaymentStatus = 'CREATED' | 'SUCCEEDED' | 'FAILED' | 'UNAPPLIED' | 'REFUNDED';
export interface Payment {
  id: string; paymentNo: string; bookingId: string; amount: number; currency?: string; status: PaymentStatus;
  provider: string; providerOrderId: string; checkoutKey?: string; failureReason?: string; capturedAt?: string;
  /** Counter payments: "UPI:UTR123" (method:reference). */
  reference?: string;
  createdAt: string;
}
export type CounterMethod = 'CASH' | 'CHEQUE' | 'DEMAND_DRAFT' | 'NEFT_RTGS' | 'UPI' | 'CARD_POS';
export const COUNTER_METHODS: CounterMethod[] = ['CASH', 'UPI', 'NEFT_RTGS', 'CHEQUE', 'DEMAND_DRAFT', 'CARD_POS'];
export type RefundStatus = 'REQUESTED' | 'PROCESSED' | 'REJECTED';
export interface Refund {
  id: number; paymentNo: string;
  /** Public booking id (as on Payment) and its number. */
  bookingId: string; bookingNo: string;
  amount: number; status: RefundStatus; reason: string;
  requestedBy?: number; decidedBy?: number; decidedAt?: string; createdAt: string;
}
export interface Commission {
  /** Internal booking id; use bookingUuid with the booking APIs. */
  id: number; bookingId: number; bookingUuid: string; bookingNo: string;
  agentUserId: number; level: number; baseAmount?: number; ratePercent: number;
  amount: number; status: 'ACCRUED' | 'APPROVED' | 'PAID' | 'CANCELLED'; approvedBy?: number; approvedAt?: string;
  paidBy?: number; paidAt?: string; payoutReference?: string; createdAt: string;
}
export interface AccountBalance { account: string; debits: number; credits: number; balance: number }

export type AgentStatus = 'PENDING_APPROVAL' | 'ACTIVE' | 'SUSPENDED' | 'REJECTED';
export interface Agent {
  userId: number; agentCode: string; firstName: string; lastName?: string; email?: string; phone?: string;
  status: AgentStatus; sponsor?: { userId: number; name: string; agentCode?: string };
  depth: number; downlineCount: number; commissionRate?: number; branchId?: number; teamId?: number;
  rejectionReason?: string; approvedAt?: string; createdAt: string;
  dateOfBirth?: string; gender?: Gender; maritalStatus?: MaritalStatus; occupation?: string; whatsappNo?: string;
  alternateNo?: string; preferredLanguage: string; agentType?: AgentType; address?: Address;
}
/** What the agent brings in: land (PLOT_LISTING), buyers (PLOT_SELLING) or both. */
export type AgentType = 'PLOT_LISTING' | 'PLOT_SELLING' | 'BOTH';
export interface CreateAgentInput {
  firstName: string; lastName?: string; email: string; phone?: string; sponsorUserId?: number; teamId?: number;
  commissionRate?: number; dateOfBirth?: string; gender?: Gender; maritalStatus?: MaritalStatus; occupation?: string;
  whatsappNo?: string; alternateNo?: string; preferredLanguage?: string; agentType?: AgentType; address?: AddressInput;
}

export interface CustomerSummary {
  userId: number; firstName: string; lastName?: string; email?: string; phone?: string; phoneVerified: boolean;
  status: string; signupChannel?: 'WEB' | 'APP' | 'ADMIN_PANEL'; onboardedByUserId?: number; createdAt: string;
}
export interface CustomerDetails {
  profile: {
    userId: number; firstName: string; lastName?: string; email?: string; emailVerified: boolean; phone?: string;
    phoneVerified: boolean; dateOfBirth?: string; gender?: string; occupation?: string; whatsappNo?: string;
    preferredLanguage?: string; intent?: string; signupChannel?: string; budgetMin?: number; budgetMax?: number;
    investmentCategories?: string[]; preferredMarkets?: string[];
  };
  addresses: { id: number; type: string; line1: string; line2?: string; village?: string; city?: string; district?: string;
    state: string; postalCode?: string; primary: boolean }[];
  consents: { type: string; granted: boolean; upToDate: boolean }[];
}

export interface PersonName { id: number; name: string; userType: 'CUSTOMER' | 'BACK_OFFICE' | 'SYSTEM' }
export interface StaffMember { id: number; name: string; email?: string; roles: string[]; teamId?: number; branchId?: number }

export type CarePlan = 'BASIC' | 'STANDARD' | 'PREMIUM';
export interface Inspection {
  id: number; inspectorUserId?: number; inspectedOn: string; boundaryIntact: boolean; encroachmentFound: boolean;
  remarks: string; hasPhoto: boolean; latitude?: number; longitude?: number;
}
export interface CareContract {
  id: string; plotCode: string; plotTitle?: string; village?: string; district?: string; plan: CarePlan;
  status: 'PENDING' | 'ACTIVE' | 'EXPIRED' | 'CANCELLED'; annualPrice: number; inspectionIntervalDays?: number;
  startDate?: string; endDate?: string; nextInspectionDue?: string; inspectionOverdue: boolean; customerUserId: number;
  inspectorUserId?: number; cancelReason?: string; inspections?: Inspection[];
}
export interface Holding {
  bookingId: string; bookingNo: string; plotCode: string; title: string; unitLabel: string; village?: string;
  district?: string; state?: string; areaSqM: number; purchasePrice: number; purchasedAt?: string; registryNumber?: string;
  currentValue: number; valuedOn?: string; gain: number; gainPercent: number; resaleStatus?: string;
}
export interface Portfolio { holdings: number; invested: number; currentValue: number; gain: number; gainPercent: number; items: Holding[] }
export interface ResaleRequest {
  /** bookingId is internal; use bookingUuid with the booking APIs. */
  id: number; bookingId: number; bookingUuid: string; bookingNo: string; customerUserId: number; askingPrice: number; note?: string;
  status: 'OPEN' | 'IN_PROGRESS' | 'CLOSED'; createdAt: string; updatedAt?: string;
}
export interface Valuation { id: number; value: number; valuedOn: string; source: string; note?: string; valuedBy?: number; createdAt: string }
export interface Reward { id: number; type: 'REFERRAL' | 'BONUS'; amount: number; status: string; expiresOn: string; redeemedAt?: string; createdAt?: string }
export interface MyRewards { availableBalance: number; rewards: Reward[] }
export interface Campaign { id: number; name: string; category: string; amount: number; startsOn: string; endsOn: string; validDays?: number; active?: boolean }

const json = (body: unknown) => ({ method: 'POST' as const, body });
const API = (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? '';
/** One idempotency key per user action, so a double click records the money once. */
export const actionKey = (prefix: string) => `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;

export const plotApi = {
  /** unrouted: only plots no branch / team owns yet (online registrations waiting for head office). */
  list: (q: { status?: PlotStatus | ''; search?: string; unrouted?: boolean; page?: number; size?: number; sort?: string } = {}) => {
    const { unrouted, ...rest } = q;
    return api<Page<PlotSummary>>('/api/v1/plots', { query: { size: 20, ...rest, unrouted: unrouted ? 'true' : undefined } });
  },
  /** Head office (PROPERTY_APPROVE with ALL scope, or SETTINGS_UPDATE): its listings and unassigned leads follow. */
  route: (id: string, branchId: number, teamId?: number) =>
    api<PlotDetail>(`/api/v1/plots/${id}/routing`, { method: 'PUT', body: { branchId, teamId } }),
  /** Kept for the customer pages. */
  mine: (status?: PlotStatus) => api<Page<PlotSummary>>('/api/v1/plots', { query: { status: status ?? '', size: 50 } }),
  reviewQueue: (page = 0) => api<Page<PlotSummary>>('/api/v1/plots/review-queue', { query: { page, size: 50 } }),
  checks: () => api<CheckDefinition[]>('/api/v1/plots/verification-checks'),
  get: (id: string) => api<PlotDetail>(`/api/v1/plots/${id}`),
  create: (body: PlotInput, ownerUserId?: number) =>
    api<PlotDetail>(ownerUserId ? `/api/v1/plots/on-behalf/${ownerUserId}` : '/api/v1/plots', json(body)),
  update: (id: string, body: PlotInput) => api<PlotDetail>(`/api/v1/plots/${id}`, { method: 'PUT', body }),
  upload: (id: string, type: DocumentType, file: File, idKind?: string, idNumber?: string) => {
    const form = new FormData();
    form.append('file', file);
    form.append('type', type);
    if (idKind) form.append('idDocumentKind', idKind);
    if (idNumber) form.append('idNumber', idNumber);
    return api<PlotDocument>(`/api/v1/plots/${id}/documents`, { method: 'POST', body: form });
  },
  deleteDocument: (id: string, docId: number) => api<string>(`/api/v1/plots/${id}/documents/${docId}`, { method: 'DELETE' }),
  uploadMedia: (id: string, file: File, opts: { cover?: boolean; caption?: string; category?: string } = {}) => {
    const form = new FormData();
    form.append('file', file);
    if (opts.cover) form.append('cover', 'true');
    if (opts.caption) form.append('caption', opts.caption);
    if (opts.category) form.append('category', opts.category);
    return api<PlotMedia>(`/api/v1/plots/${id}/media`, { method: 'POST', body: form });
  },
  deleteMedia: (id: string, mediaId: number) => api<string>(`/api/v1/plots/${id}/media/${mediaId}`, { method: 'DELETE' }),
  submit: (id: string) => api<PlotDetail>(`/api/v1/plots/${id}/submit`, { method: 'POST' }),
  withdraw: (id: string, reason: string) => api<PlotDetail>(`/api/v1/plots/${id}/withdraw`, json({ reason })),
  reviewDocument: (id: string, docId: number, status: 'ACCEPTED' | 'REJECTED', note?: string) =>
    api<PlotDocument>(`/api/v1/plots/${id}/documents/${docId}/review`, { method: 'PUT', body: { status, note } }),
  check: (id: string, code: string, result: CheckResult, note?: string) =>
    api<PlotDetail>(`/api/v1/plots/${id}/checks/${code}`, { method: 'PUT', body: { result, note } }),
  approve: (id: string) => api<PlotDetail>(`/api/v1/plots/${id}/approve`, { method: 'POST' }),
  reject: (id: string, reason: string) => api<PlotDetail>(`/api/v1/plots/${id}/reject`, json({ reason })),
  revealId: (id: string, docId: number) => api<{ kind: string; number: string }>(`/api/v1/plots/${id}/documents/${docId}/id-number`),
  /** Protected: download with downloadFile() / fetchBlobUrl(), not a plain link. */
  fileUrl: (id: string, docId: number) => `/api/v1/plots/${id}/documents/${docId}/file`,
  mediaFileUrl: (id: string, mediaId: number) => `/api/v1/plots/${id}/media/${mediaId}/file`,
};

export const listingApi = {
  search: (query: ListingSearch | Record<string, string | number | undefined>) =>
    api<Page<Listing>>('/api/v1/listings', { query: query as Record<string, string | number | undefined> }),
  get: (id: string) => api<Listing>(`/api/v1/listings/${id}`),
  mediaUrl: (id: string, mediaId: number) => `${API}/api/v1/listings/${id}/media/${mediaId}`,
  manage: (status?: ListingStatus | '', page = 0) =>
    api<Page<ManagedListing>>('/api/v1/listings/manage', { query: { status: status ?? '', page, size: 50 } }),
  manageOne: (id: string) => api<ManagedListing>(`/api/v1/listings/manage/${id}`),
  create: (body: { plotId: string; saleMode: 'WHOLE' | 'SHARED'; title: string; description?: string; price?: number;
    tokenPercent?: number; units?: { label?: string; areaSqM: number; price: number }[] }) =>
    api<ManagedListing>('/api/v1/listings', json(body)),
  action: (id: string, action: 'publish' | 'pause' | 'close', reason?: string) =>
    api<ManagedListing>(`/api/v1/listings/${id}/${action}`, { method: 'POST', body: action === 'close' ? { reason } : undefined }),
  reprice: (id: string, unitId: number, price: number) =>
    api<Unit>(`/api/v1/listings/${id}/units/${unitId}/price`, { method: 'PUT', body: { price } }),
  favorite: (id: string, on: boolean) => api<string>(`/api/v1/me/favorites/${id}`, { method: on ? 'PUT' : 'DELETE' }),
  favorites: () => api<Listing[]>('/api/v1/me/favorites'),
  ask: (id: string, message: string) => api<Inquiry>(`/api/v1/listings/${id}/inquiries`, json({ message })),
  myInquiries: () => api<Page<Inquiry>>('/api/v1/me/inquiries'),
  leads: (status?: LeadStatus | '', page = 0) =>
    api<Page<Inquiry>>('/api/v1/inquiries', { query: { status: status ?? '', page, size: 100 } }),
  logLead: (body: { listingId: string; customerUserId: number; message: string }) => api<Inquiry>('/api/v1/inquiries', json(body)),
  updateLead: (id: number, change: LeadStatus | { status?: LeadStatus; assignedToUserId?: number }) =>
    api<Inquiry>(`/api/v1/inquiries/${id}`, { method: 'PATCH', body: typeof change === 'string' ? { status: change } : change }),
};

export const bookingApi = {
  /** Customers book for themselves; staff pass the customer's id. */
  book: (listingId: string, unitId: number, agentCode?: string, customerUserId?: number) =>
    api<Booking>('/api/v1/bookings', json({ listingId, unitId, agentCode: agentCode || undefined, customerUserId })),
  list: (status?: BookingStatus | '', page = 0) =>
    api<Page<Booking>>('/api/v1/bookings', { query: { status: status ?? '', page, size: 50 } }),
  get: (id: string) => api<Booking>(`/api/v1/bookings/${id}`),
  cancel: (id: string, reason: string) => api<Booking>(`/api/v1/bookings/${id}/cancel`, json({ reason })),
  register: (id: string, registryNumber: string, registryDate: string) =>
    api<Booking>(`/api/v1/bookings/${id}/registry`, json({ registryNumber, registryDate })),
  pay: (id: string, amount: number) => api<Payment>(`/api/v1/bookings/${id}/payments`, {
    method: 'POST', body: { amount }, headers: { 'Idempotency-Key': actionKey(`pay-${id.slice(0, 8)}`) } }),
  /** Money received at the office (staff). Pass the same key when retrying the same receipt. */
  payAtCounter: (id: string, body: { amount: number; method: CounterMethod; reference: string }, key = actionKey('ctr')) =>
    api<Payment>(`/api/v1/bookings/${id}/payments/counter`, { method: 'POST', body, headers: { 'Idempotency-Key': key } }),
  payments: (id: string) => api<Payment[]>(`/api/v1/bookings/${id}/payments`),
  /** Where the money of a cancelled booking is (buyer, their agent, the branch). */
  refunds: (id: string) => api<Refund[]>(`/api/v1/bookings/${id}/refunds`),
  simulate: (paymentId: string) => api<Payment>(`/api/v1/payments/${paymentId}/simulate-capture`, { method: 'POST' }),
};

export const financeApi = {
  payments: (status?: PaymentStatus | '', page = 0) =>
    api<Page<Payment>>('/api/v1/payments', { query: { status: status ?? '', page, size: 50 } }),
  pendingRefunds: () => api<Refund[]>('/api/v1/refunds/pending'),
  /** History, newest first (PAYMENT_REFUND or PAYMENT_VIEW scope; customers: their own). */
  refunds: (status?: RefundStatus | '', page = 0) =>
    api<Page<Refund>>('/api/v1/refunds', { query: { status: status ?? '', page, size: 50 } }),
  refund: (id: number, approve: boolean, reason?: string) =>
    api<Refund>(`/api/v1/refunds/${id}/${approve ? 'approve' : 'reject'}`, approve ? { method: 'POST' } : json({ reason })),
  commissions: (status?: Commission['status'] | '', page = 0) =>
    api<Page<Commission>>('/api/v1/commissions', { query: { status: status ?? '', page, size: 50 } }),
  approveCommission: (id: number) => api<Commission>(`/api/v1/commissions/${id}/approve`, { method: 'POST' }),
  payCommission: (id: number, payoutReference: string) =>
    api<Commission>(`/api/v1/commissions/${id}/pay`, json({ payoutReference })),
  balances: () => api<AccountBalance[]>('/api/v1/ledger/balances'),
};

export const agentApi = {
  me: () => api<Agent>('/api/v1/agents/me'),
  list: (q: { status?: AgentStatus | ''; search?: string; sponsorUserId?: number; page?: number } | string = {}) =>
    api<Page<Agent>>('/api/v1/agents', { query: typeof q === 'string' ? { status: q, size: 100 } : { size: 100, ...q } }),
  get: (id: number) => api<Agent>(`/api/v1/agents/${id}`),
  create: (body: CreateAgentInput) => api<Agent>('/api/v1/agents', json(body)),
  approve: (id: number) => api<Agent>(`/api/v1/agents/${id}/approve`, { method: 'POST' }),
  reject: (id: number, reason: string) => api<Agent>(`/api/v1/agents/${id}/reject`, json({ reason })),
  update: (id: number, body: { commissionRate?: number; status?: 'ACTIVE' | 'SUSPENDED' }) =>
    api<Agent>(`/api/v1/agents/${id}`, { method: 'PATCH', body }),
  /** Assisted onboarding of a customer (they claim the account by phone OTP). */
  onboardCustomer: (body: { firstName: string; lastName?: string; phone: string; email?: string }) =>
    api<{ userId: number; firstName: string; lastName?: string; phone: string; email?: string; onboardedByUserId: number }>(
      '/api/v1/customers', json(body)),
};

export const customerApi = {
  search: (search?: string, page = 0) =>
    api<Page<CustomerSummary>>('/api/v1/admin/customers', { query: { search, page, size: 20 } }),
  get: (id: number) => api<CustomerDetails>(`/api/v1/admin/customers/${id}`),
};

export const directoryApi = {
  names: (ids: number[]) => api<PersonName[]>('/api/v1/admin/directory/names', { query: { ids: ids.join(',') } }),
  staff: (search?: string, permission?: string) =>
    api<StaffMember[]>('/api/v1/admin/directory/staff', { query: { search, permission } }),
};

export const careApi = {
  list: (q: { status?: CareContract['status'] | ''; overdue?: boolean; page?: number } | boolean = {}) => {
    const query = typeof q === 'boolean' ? { overdue: String(q) } : { status: q.status ?? '', overdue: q.overdue ? 'true' : '', page: q.page };
    return api<Page<CareContract>>('/api/v1/care/contracts', { query: { size: 50, ...query } });
  },
  get: (id: string) => api<CareContract>(`/api/v1/care/contracts/${id}`),
  request: (plotId: string, plan: string) => api<CareContract>('/api/v1/care/contracts', json({ plotId, plan })),
  activate: (id: string, inspectorUserId: number, startDate: string) =>
    api<CareContract>(`/api/v1/care/contracts/${id}/activate`, json({ inspectorUserId, startDate })),
  cancel: (id: string, reason: string) => api<CareContract>(`/api/v1/care/contracts/${id}/cancel`, json({ reason })),
  inspect: (id: string, data: { inspectedOn: string; boundaryIntact: boolean; encroachmentFound: boolean; remarks: string;
    latitude?: number; longitude?: number }, photo?: File) => {
    const form = new FormData();
    form.append('data', new Blob([JSON.stringify(data)], { type: 'application/json' }));
    if (photo) form.append('photo', photo);
    return api<CareContract>(`/api/v1/care/contracts/${id}/inspections`, { method: 'POST', body: form });
  },
  photoUrl: (id: string, inspectionId: number) => `/api/v1/care/contracts/${id}/inspections/${inspectionId}/photo`,
};

export const portfolioApi = {
  mine: () => api<Portfolio>('/api/v1/me/portfolio'),
  resale: (bookingId: string, askingPrice: number, note?: string) =>
    api<ResaleRequest>(`/api/v1/me/portfolio/${bookingId}/resale`, json({ askingPrice, note })),
  value: (plotId: string, value: number, valuedOn: string, source = 'MANUAL', note?: string) =>
    api<Valuation>('/api/v1/portfolio/valuations', json({ plotId, value, valuedOn, source, note })),
  valuations: (plotId: string) => api<Valuation[]>('/api/v1/portfolio/valuations', { query: { plotId } }),
  resaleRequests: () => api<ResaleRequest[]>('/api/v1/portfolio/resale-requests'),
  updateResale: (id: number, status: ResaleRequest['status']) =>
    api<ResaleRequest>(`/api/v1/portfolio/resale-requests/${id}`, { method: 'PATCH', body: { status } }),
};

export const rewardApi = {
  mine: () => api<MyRewards>('/api/v1/me/rewards'),
  referral: () => api<{ code: string; usedCount: number; maxUses?: number;
    referrals: { firstName: string; status: string; joinedAt?: string }[] }>('/api/v1/me/referral'),
  campaigns: () => api<Campaign[]>('/api/v1/rewards/campaigns'),
  createCampaign: (body: { name: string; category: string; amount: number; startsOn: string; endsOn: string; validDays?: number }) =>
    api<Campaign>('/api/v1/rewards/campaigns', json(body)),
  grant: (campaignId: number, userId: number) => api<Reward>('/api/v1/rewards/grants', json({ campaignId, userId })),
  redeem: (rewardId: number, reference: string) => api<Reward>(`/api/v1/rewards/${rewardId}/redeem`, json({ reference })),
};

/** Kept for older screens; new code uses lib/format. */
export const rupees = (value?: number) =>
  value == null ? '—' : `₹${Number(value).toLocaleString('en-IN', { maximumFractionDigits: 0 })}`;
