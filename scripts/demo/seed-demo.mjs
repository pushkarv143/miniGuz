#!/usr/bin/env node
/**
 * Fills an EMPTY local MiniGaj database with a realistic office: staff in every role,
 * agents, sellers and buyers, plots at every stage, listings, bookings, payments, leads,
 * care and rewards. Development only - it relies on EMAIL_PROVIDER=log (invitation links
 * are read from the backend's output) and payment simulation (dev profile).
 *
 *   node scripts/demo/seed-demo.mjs <backend-output.log>
 *
 * Env: API (default http://localhost:9090), BOOTSTRAP_ADMIN_EMAIL, BOOTSTRAP_ADMIN_PASSWORD
 * (the values the backend was started with). Demo accounts: see scripts/demo/README.md.
 */
import { readFileSync } from 'node:fs';
import { landscapePng } from './png.mjs';

const API = process.env.API ?? 'http://localhost:9090';
const LOG = process.argv[2];
const DOMAIN = 'demo.minigaj.test';
/** Test-only password shared by every demo account (documented in README.md). */
const PASSWORD = 'Demo#Plots2026!';
const PDF = Buffer.from('%PDF-1.7\n% MiniGaj demo document\n1 0 obj << >> endobj\ntrailer << >>\n%%EOF\n');

if (!LOG) throw new Error('Usage: node scripts/demo/seed-demo.mjs <backend-output.log>');

// --- HTTP helpers ---------------------------------------------------------------

async function call(method, path, token, body, headers = {}) {
  const multipart = body instanceof FormData;
  const response = await fetch(`${API}${path}`, {
    method,
    headers: { Accept: 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(body !== undefined && !multipart ? { 'Content-Type': 'application/json' } : {}), ...headers },
    body: body === undefined ? undefined : multipart ? body : JSON.stringify(body),
  });
  const text = await response.text();
  const json = text ? JSON.parse(text) : {};
  if (!response.ok || json.success === false) {
    throw new Error(`${method} ${path} -> ${response.status} ${json.error?.code ?? ''} ${json.error?.message ?? text}`
      + (json.error?.details ? ` ${JSON.stringify(json.error.details)}` : ''));
  }
  return json.data;
}
const get = (token, path) => call('GET', path, token);
const post = (token, path, body, headers) => call('POST', path, token, body, headers);

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const step = (text) => console.log(`\n▸ ${text}`);

async function loginBackOffice(email, password = PASSWORD) {
  return (await post(null, '/api/v1/auth/backoffice/login', { email, password, deviceName: 'Demo seed' })).accessToken;
}
async function loginCustomer(email) {
  return (await post(null, '/api/v1/auth/login', { email, password: PASSWORD, deviceName: 'Demo seed' })).accessToken;
}

/** Reads the newest invitation link for `email` from the backend's dev-email log lines. */
async function invitationToken(email) {
  for (let attempt = 0; attempt < 20; attempt++) {
    const log = readFileSync(LOG, 'utf8');
    const at = log.lastIndexOf(`INVITATION to ${email}`);
    if (at >= 0) {
      const match = /activate-account\?token=([A-Za-z0-9_\-.~%]+)/.exec(log.slice(at));
      if (match) return decodeURIComponent(match[1]);
    }
    await sleep(500);
  }
  throw new Error(`No invitation email for ${email} in ${LOG}`);
}

async function acceptInvitation(email) {
  await post(null, '/api/v1/auth/invitation/accept', { token: await invitationToken(email), password: PASSWORD });
}

const key = (prefix) => `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;

// --- The company -----------------------------------------------------------------

step('Super admin: first sign-in and password change');
const bootEmail = process.env.BOOTSTRAP_ADMIN_EMAIL;
let root = await loginBackOffice(bootEmail, process.env.BOOTSTRAP_ADMIN_PASSWORD);
const me = await get(root, '/api/v1/auth/me');
if (me.forcePasswordChange) {
  await post(root, '/api/v1/auth/password/change', { currentPassword: process.env.BOOTSTRAP_ADMIN_PASSWORD,
    newPassword: PASSWORD, revokeOtherSessions: true });
  root = await loginBackOffice(bootEmail);
}

step('Branch and sales team');
const branch = await post(root, '/api/v1/admin/branches', { code: 'JPR', name: 'Jaipur head office' });
const team = await post(root, `/api/v1/admin/branches/${branch.id}/teams`, { name: 'Jaipur sales' });

step('Staff accounts (invited, then activated)');
const roles = Object.fromEntries((await get(root, '/api/v1/admin/roles')).map((r) => [r.name, r.id]));
const STAFF = [
  ['Priya', 'Sharma', 'priya.pm', 'PROPERTY_MANAGER', '+919810000001'],
  ['Rohit', 'Verma', 'rohit.sm', 'SALES_MANAGER', '+919810000002'],
  ['Neha', 'Gupta', 'neha.fm', 'FINANCE_MANAGER', '+919810000003'],
  ['Arjun', 'Mehta', 'arjun.fe', 'FINANCE_EXECUTIVE', '+919810000004'],
  ['Sunita', 'Rao', 'sunita.cs', 'CUSTOMER_SUPPORT', '+919810000005'],
  ['Vikram', 'Singh', 'vikram.admin', 'ADMIN', '+919810000006'],
];
const staff = {};
for (const [firstName, lastName, local, role, phone] of STAFF) {
  const email = `${local}@${DOMAIN}`;
  await post(root, '/api/v1/admin/users', { firstName, lastName, email, phone, roleIds: [roles[role]],
    permissionIds: [], branchId: branch.id, teamId: team.id });
  await acceptInvitation(email);
  staff[local] = await loginBackOffice(email);
  console.log(`  ${role.padEnd(18)} ${email}`);
}

step('Agents: Ravi, and Sita in his downline');
const ravi = await post(root, '/api/v1/agents', { firstName: 'Ravi', lastName: 'Kumar', email: `ravi.agent@${DOMAIN}`,
  phone: '+919829000001', teamId: team.id, commissionRate: 2 });
await acceptInvitation(`ravi.agent@${DOMAIN}`);
const raviToken = await loginBackOffice(`ravi.agent@${DOMAIN}`);
await post(root, '/api/v1/agents', { firstName: 'Sita', lastName: 'Meena', email: `sita.agent@${DOMAIN}`,
  phone: '+919829000002', sponsorUserId: ravi.userId, teamId: team.id });
await acceptInvitation(`sita.agent@${DOMAIN}`);
const sitaToken = await loginBackOffice(`sita.agent@${DOMAIN}`);
const sitaCode = (await get(sitaToken, '/api/v1/agents/me')).agentCode;
// Sita recruits a sub-agent: waits for a manager's approval.
await post(sitaToken, '/api/v1/agents', { firstName: 'Manoj', lastName: 'Yadav', email: `manoj.agent@${DOMAIN}`,
  phone: '+919829000003' });

step('Customers: website buyers and walk-in sellers');
const BUYERS = [['Amit', 'Singh', 'amit'], ['Kavya', 'Iyer', 'kavya'], ['Deepak', 'Jain', 'deepak'], ['Ananya', 'Bose', 'ananya']];
const buyers = {};
for (const [firstName, lastName, local] of BUYERS) {
  const email = `${local}@${DOMAIN}`;
  await post(null, '/api/v1/auth/customer/register', { firstName, lastName, email, password: PASSWORD,
    acceptTerms: true, channel: 'WEB' });
  const token = await loginCustomer(email);
  buyers[local] = { token, id: (await get(token, '/api/v1/auth/me')).id };
}
const SELLERS = [['Kamla', 'Devi', '9887000001'], ['Mohan', 'Lal', '9887000002'], ['Harish', 'Choudhary', '9887000003'],
  ['Geeta', 'Bai', '9887000004'], ['Suresh', 'Saini', '9887000005']];
const sellers = [];
for (const [firstName, lastName, phone] of SELLERS) {
  sellers.push(await post(raviToken, '/api/v1/customers', { firstName, lastName, phone }));
}

// --- Land: intake, verification, listing -----------------------------------------

const PLOTS = [
  { seller: 0, kind: 'RESIDENTIAL', title: '200 gaj residential plot near Sanganer airport', village: 'Sanganer', district: 'Jaipur',
    area: 200, unit: 'GAJ', price: 3600000, lat: 26.8205, lng: 75.8019, facing: 'E', road: 30, corner: false,
    description: 'JDA-approved colony, 30 ft road, 5 minutes from the airport road. Boundary wall on two sides, water and electricity lines at the plot.',
    sale: { mode: 'WHOLE', price: 3600000 } },
  { seller: 1, kind: 'RESIDENTIAL', title: 'East-facing plots in Jagatpura (4 units)', village: 'Jagatpura', district: 'Jaipur',
    area: 400, unit: 'GAJ', price: 7400000, lat: 26.8239, lng: 75.8722, facing: 'E', road: 40, corner: true,
    description: 'One 400 gaj corner plot split into four 100 gaj units. Close to the ring road, schools and the metro extension.',
    sale: { mode: 'SHARED', units: [['Unit A (corner)', 100, 1950000], ['Unit B', 100, 1850000], ['Unit C', 100, 1800000], ['Unit D', 100, 1800000]] } },
  { seller: 2, kind: 'AGRICULTURAL', title: '2 bigha farm land on Ajmer Road', village: 'Bagru', district: 'Jaipur',
    area: 2, unit: 'BIGHA', price: 4500000, lat: 26.8143, lng: 75.5463, facing: 'N', road: 20, corner: false,
    description: 'Fertile irrigated land with a working tubewell and a 20 ft kachha road. Mutation done, jamabandi clear.',
    sale: { mode: 'WHOLE', price: 4500000 } },
  { seller: 3, kind: 'COMMERCIAL', title: 'Commercial corner plot, Vaishali Nagar', village: 'Vaishali Nagar', district: 'Jaipur',
    area: 150, unit: 'GAJ', price: 12000000, lat: 26.9124, lng: 75.7427, facing: 'NE', road: 60, corner: true,
    description: 'Prime corner on a 60 ft road in the Vaishali Nagar market. Commercial land use approved.',
    sale: { mode: 'WHOLE', price: 12000000 } },
  { seller: 4, kind: 'INDUSTRIAL', title: 'Highway-touch industrial land, Bhiwadi', village: 'Khushkhera', district: 'Alwar',
    area: 1, unit: 'ACRE', price: 24000000, lat: 28.1716, lng: 76.7908, facing: 'W', road: 80, corner: false,
    description: 'One acre in the RIICO belt with frontage on NH-48. Power substation 2 km away.',
    sale: { mode: 'WHOLE', price: 24000000 } },
  { seller: 0, kind: 'RESIDENTIAL', title: 'Gated colony plot, Mansarovar', village: 'Mansarovar', district: 'Jaipur',
    area: 250, unit: 'GAJ', price: 5200000, lat: 26.8505, lng: 75.7628, facing: 'N', road: 40, corner: false,
    description: 'Gated society with a park, temple and 24x7 security. Registry and possession ready.',
    sale: { mode: 'WHOLE', price: 5200000 } },
  { seller: 1, kind: 'RESIDENTIAL', title: 'Plot near Pushkar Road', village: 'Pushkar Road', district: 'Ajmer',
    area: 180, unit: 'GAJ', price: 2100000, lat: 26.4891, lng: 74.6153, facing: 'S', road: 30, corner: false,
    description: 'Peaceful colony near the Pushkar bypass.', stopAt: 'SUBMITTED' },
  { seller: 2, kind: 'AGRICULTURAL', title: 'Farm land in Chomu', village: 'Chomu', district: 'Jaipur',
    area: 5, unit: 'BIGHA', price: 9000000, lat: 27.1696, lng: 75.7247, facing: 'E', road: 20, corner: false,
    description: 'Five bigha with a boundary of stones; documents are being collected.', stopAt: 'DRAFT' },
];
const GAJ = 0.83612736;

const reviewer = staff['priya.pm'];
const checks = await get(reviewer, '/api/v1/plots/verification-checks');
const listings = [];
for (const [index, p] of PLOTS.entries()) {
  step(`Plot: ${p.title}`);
  const owner = sellers[p.seller];
  const plot = await post(raviToken, `/api/v1/plots/on-behalf/${owner.userId}`, {
    title: p.title, description: p.description, plotType: p.kind, area: p.area, areaUnit: p.unit, facing: p.facing,
    cornerPlot: p.corner, roadWidthFt: p.road, village: p.village, district: p.district, state: 'Rajasthan',
    latitude: p.lat, longitude: p.lng, khasraNumber: `${120 + index * 7}/${index + 2}`, surveyNumber: `S-${4410 + index}`,
    askingPrice: p.price, marketValue: Math.round(p.price * 1.05), governmentRate: Math.round(p.price * 0.7),
  });
  const id = plot.summary.id;
  for (let photo = 0; photo < (p.stopAt === 'DRAFT' ? 1 : 3); photo++) {
    const form = new FormData();
    form.append('file', new Blob([landscapePng(index * 3 + photo + 1, p.kind)], { type: 'image/png' }), `photo-${photo + 1}.png`);
    if (photo === 0) form.append('cover', 'true');
    await post(raviToken, `/api/v1/plots/${id}/media`, form);
  }
  const documents = p.stopAt === 'DRAFT' ? ['SALE_DEED'] : ['SALE_DEED', 'REGISTRY', 'ADDRESS_PROOF', 'IDENTITY_PROOF', 'TAX_RECEIPT'];
  for (const type of documents) {
    const form = new FormData();
    form.append('file', new Blob([PDF], { type: 'application/pdf' }), `${type.toLowerCase()}.pdf`);
    form.append('type', type);
    if (type === 'IDENTITY_PROOF') {
      form.append('idDocumentKind', 'AADHAAR');
      form.append('idNumber', `2${String(234567890 + index * 1111).padStart(11, '0')}`);
    }
    await post(raviToken, `/api/v1/plots/${id}/documents`, form);
  }
  if (p.stopAt === 'DRAFT') continue;
  await post(raviToken, `/api/v1/plots/${id}/submit`);
  if (p.stopAt === 'SUBMITTED') continue;

  const detail = await get(reviewer, `/api/v1/plots/${id}`);
  for (const doc of detail.documents) {
    await call('PUT', `/api/v1/plots/${id}/documents/${doc.id}/review`, reviewer, { status: 'ACCEPTED' });
  }
  for (const check of checks.filter((c) => c.mandatory)) {
    await call('PUT', `/api/v1/plots/${id}/checks/${check.code}`, reviewer, { result: 'PASS', note: 'Checked at the tehsil office' });
  }
  await call('PUT', `/api/v1/plots/${id}/checks/LAWYER_VERIFIED`, reviewer, { result: 'PASS', note: 'Title opinion on file' });
  await post(reviewer, `/api/v1/plots/${id}/approve`);
  const listing = await post(reviewer, '/api/v1/listings', p.sale.mode === 'WHOLE'
    ? { plotId: id, saleMode: 'WHOLE', title: p.title, price: p.sale.price, tokenPercent: 10 }
    : { plotId: id, saleMode: 'SHARED', title: p.title, tokenPercent: 10,
      units: p.sale.units.map(([label, gaj, price]) => ({ label, areaSqM: Math.round(gaj * GAJ * 100) / 100, price })) });
  await post(reviewer, `/api/v1/listings/${listing.listing.id}/publish`);
  listings.push({ ...p, plotId: id, listing: await get(null, `/api/v1/listings/${listing.listing.id}`) });
}

// --- Sales -------------------------------------------------------------------------

const byTitle = (part) => listings.find((l) => l.title.includes(part)).listing;

step('Website enquiries become leads for the agent');
await post(buyers.amit.token, `/api/v1/listings/${byTitle('farm land').id}/inquiries`, { message: 'Is the tubewell working? Can I visit on Sunday morning?' });
await post(buyers.amit.token, `/api/v1/listings/${byTitle('Vaishali').id}/inquiries`, { message: 'What is the final price for a cash deal?' });
await post(buyers.ananya.token, `/api/v1/listings/${byTitle('Mansarovar').id}/inquiries`, { message: 'Is a home loan possible on this plot?' });
await call('PUT', `/api/v1/me/favorites/${byTitle('Jagatpura').id}`, buyers.ananya.token);
const leads = await get(raviToken, '/api/v1/inquiries');
await call('PATCH', `/api/v1/inquiries/${leads.content.at(-1).id}`, raviToken, { status: 'CONTACTED' });
await post(raviToken, '/api/v1/inquiries', { listingId: byTitle('Bhiwadi').id, customerUserId: buyers.deepak.id,
  message: 'Walked into the Jaipur office; wants a site visit with his partner next week.' });

step('Kavya buys the Sanganer plot online and the registry is done');
const sanganer = byTitle('Sanganer');
let booking = await post(buyers.kavya.token, '/api/v1/bookings', { listingId: sanganer.id, unitId: sanganer.units[0].id, agentCode: sitaCode });
for (const amount of [booking.tokenAmount, booking.unitPrice - booking.tokenAmount]) {
  const payment = await post(buyers.kavya.token, `/api/v1/bookings/${booking.id}/payments`, { amount }, { 'Idempotency-Key': key('kavya') });
  await post(buyers.kavya.token, `/api/v1/payments/${payment.id}/simulate-capture`);
}
await post(staff['rohit.sm'], `/api/v1/bookings/${booking.id}/registry`, { registryNumber: 'JPR/2026/18452',
  registryDate: new Date().toISOString().slice(0, 10) });
const kavyaBooking = booking.id;

step('Amit reserves a Jagatpura unit and pays the token online');
const jagatpura = byTitle('Jagatpura');
booking = await post(buyers.amit.token, '/api/v1/bookings', { listingId: jagatpura.id, unitId: jagatpura.units[1].id });
let payment = await post(buyers.amit.token, `/api/v1/bookings/${booking.id}/payments`, { amount: booking.tokenAmount }, { 'Idempotency-Key': key('amit') });
await post(buyers.amit.token, `/api/v1/payments/${payment.id}/simulate-capture`);

step('Office desk: Ravi books Mansarovar for walk-in Deepak, token taken in cash');
const mansarovar = byTitle('Mansarovar');
booking = await post(raviToken, '/api/v1/bookings', { listingId: mansarovar.id, unitId: mansarovar.units[0].id, customerUserId: buyers.deepak.id });
await post(staff['arjun.fe'], `/api/v1/bookings/${booking.id}/payments/counter`, { amount: booking.tokenAmount, method: 'CASH',
  reference: 'JPR-RCPT-0001' }, { 'Idempotency-Key': key('ctr') });

step('A reservation that waits for its token (expires in 15 minutes)');
await post(raviToken, '/api/v1/bookings', { listingId: jagatpura.id, unitId: jagatpura.units[2].id, customerUserId: buyers.ananya.id });

step('A cancelled booking waiting for a refund decision');
booking = await post(buyers.ananya.token, '/api/v1/bookings', { listingId: jagatpura.id, unitId: jagatpura.units[3].id });
payment = await post(buyers.ananya.token, `/api/v1/bookings/${booking.id}/payments`, { amount: booking.tokenAmount }, { 'Idempotency-Key': key('ananya') });
await post(buyers.ananya.token, `/api/v1/payments/${payment.id}/simulate-capture`);
await post(buyers.ananya.token, `/api/v1/bookings/${booking.id}/cancel`, { reason: 'Bought a plot closer to work' });

// --- After the sale ---------------------------------------------------------------

step('Commissions accrue after the registry; the sales manager approves them');
await sleep(4000); // the outbox dispatcher runs every 2 s
for (const commission of (await get(staff['rohit.sm'], '/api/v1/commissions?status=ACCRUED')).content) {
  await post(staff['rohit.sm'], `/api/v1/commissions/${commission.id}/approve`).catch((e) => console.log(`  (skipped: ${e.message})`));
}

step('Valuation and property care for Kavya');
const sanganerPlot = listings.find((l) => l.title.includes('Sanganer')).plotId;
await post(reviewer, '/api/v1/portfolio/valuations', { plotId: sanganerPlot, value: 4100000, valuedOn: new Date().toISOString().slice(0, 10),
  source: 'MARKET_SURVEY', note: 'Recent sales in the colony at ₹20,500/gaj' });
const care = await post(buyers.kavya.token, '/api/v1/care/contracts', { plotId: sanganerPlot, plan: 'STANDARD' });
await post(reviewer, `/api/v1/care/contracts/${care.id}/activate`, { inspectorUserId: ravi.userId,
  startDate: new Date(Date.now() - 40 * 86400000).toISOString().slice(0, 10) });
await post(buyers.kavya.token, `/api/v1/me/portfolio/${kavyaBooking}/resale`, { askingPrice: 4400000, note: 'Open to offers after Diwali' })
  .catch((e) => console.log(`  (resale skipped: ${e.message})`));

step('Festive bonus campaign');
const today = new Date();
await post(root, '/api/v1/rewards/campaigns', { name: 'Diwali dhamaka', category: 'FESTIVE', amount: 2100,
  startsOn: today.toISOString().slice(0, 10), endsOn: new Date(today.getTime() + 30 * 86400000).toISOString().slice(0, 10) });

console.log(`\n✔ Demo data ready: ${listings.length} live listings. Sign in at http://localhost:3000 (see scripts/demo/README.md).`);
