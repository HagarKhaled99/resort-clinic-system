// =============================================================
//  Login, logout and roles (owner: Hagar).
//  Roles: doctor, nurse, patient (TA comment 1) and hotel (the hotel's system).
//
//  Patients log in with their ROOM (doctor's feedback): every hotel room has one
//  permanent account, e.g. SR-214 (hotel code + room), shared by everybody in the room.
//  The HOTEL checks the guests in (all people in the room + a password, see hotel.js); at check-out –
//  or automatically after the departure day – the account is switched off. Who is in the room is in
//  stayStore / roomGuests.js; a guest becomes a clinic patient only when they use the clinic.
//  Resort employees (no hotel room) get a phone-number account from the hotel.
//  Doctors and nurses only see the rooms and reset forgotten passwords.
//
//  - With REACT_APP_API_URL set: the backend (/api/auth/...), JWT token.
//  - Without it (demo mode): the demo accounts and rooms below, kept in this browser.
//  The logged-in user is kept in sessionStorage: a refresh keeps you logged in,
//  closing the browser logs you out (safer on a shared clinic computer).
// =============================================================
import { apiFetch, isBackendEnabled, setToken, clearToken } from './api';
import { localISO, localISOInDays } from './dates';
import { closeStay, guestsInRoom } from './stayStore';

const KEY = 'resortClinicUser';
const PATIENT_ACCOUNTS_KEY = 'resortClinicPatientAccounts';
const ROOMS_KEY = 'resortClinicRoomAccounts.v2'; // v2: shared rooms (V20)
const STAFF_PASSWORDS_KEY = 'resortClinicStaffPasswords'; // demo mode: changed staff passwords
const MUST_CHANGE_KEY = 'resortClinicMustChangePassword'; // demo mode: usernames with a temporary password
const RESET_REQUESTS_KEY = 'resortClinicPasswordResetRequests';
export const RESET_NO_MATCH =
  'The phone number or check-in date does not match what the hotel saved for this room. Please check them or ask reception.';
/** Fired when a reset request is sent or handled (the top-bar badge and the requests panel listen). */
export const RESET_REQUESTS_CHANGED = 'password-reset-requests-changed';

// Demo staff accounts, password 1234 (same as the backend demo users, Flyway V2).
export const DEMO_USERS = [
  { username: 'doctor', password: '1234', name: 'Dr. Mena', role: 'doctor' },
  { username: 'nurse', password: '1234', name: 'Nurse Mona Ali', role: 'nurse' },
  { username: 'nurse2', password: '1234', name: 'Nurse Salma Adel', role: 'nurse' }, // evening shift (demo V902)
  { username: 'nurse3', password: '1234', name: 'Nurse Rania Mostafa', role: 'nurse' }, // night shift
  { username: 'hotel', password: '1234', name: 'Hotel front desk', role: 'hotel' }, // the resort's central system: all hotels
  // Each hotel's reception: only the rooms of its own hotel (Flyway V14)
  { username: 'sunrise', password: '1234', name: 'Sunrise Resort reception', role: 'hotel', hotelCode: 'SR' },
  { username: 'coralbay', password: '1234', name: 'Coral Bay Hotel reception', role: 'hotel', hotelCode: 'CB' },
  { username: 'desertrose', password: '1234', name: 'Desert Rose Hotel reception', role: 'hotel', hotelCode: 'DR' },
];

// Demo login per tab (the patient demo is the guest checked in to room SR-214)
export const DEMO_LOGINS = { doctor: 'doctor', nurse: 'nurse', patient: 'SR-214' };

export const ROLE_LABELS = { doctor: 'Doctor', nurse: 'Nurse', patient: 'Patient', hotel: 'Hotel' };

// Where each role lands after login
const HOME = { patient: '/portal', hotel: '/hotel' };
export const homePathFor = (role) => HOME[role] || '/dashboard';

const todayIso = () => localISO();
const inDays = (n) => localISOInDays(n);
export const normalRoom = (roomId) => String(roomId || '').trim().toUpperCase();

function readList(key) {
  try {
    const saved = JSON.parse(localStorage.getItem(key));
    return Array.isArray(saved) ? saved : null;
  } catch {
    return null;
  }
}

export const getLocalPatientAccounts = () => readList(PATIENT_ACCOUNTS_KEY) || [];
export const saveLocalPatientAccounts = (accounts) => localStorage.setItem(PATIENT_ACCOUNTS_KEY, JSON.stringify(accounts));

// ---------- Room accounts (demo mode) – same rooms as the backend migration V10 ----------

// guestName = the main guest; checkInId changes at every check-in (a session of the guests before ends with it)
const seedRooms = () => [
  { roomId: 'SR-214', guestName: 'Anna Müller', password: '1234', checkOutDate: inDays(365), active: true, checkInId: 'demo-sr-214' },
  ...['SR-220', 'SR-412', 'CB-108', 'CB-119', 'DR-101'].map((roomId) => ({
    roomId, guestName: null, password: null, checkOutDate: null, active: false, checkInId: null,
  })),
];

export const emptyRoom = (room) => {
  const { patientId: _old, ...rest } = room;
  return { ...rest, guestName: null, password: null, checkOutDate: null, active: false, checkInId: null };
};

/** Rooms whose departure day has passed are checked out automatically. (Demo mode; also used by hotel.js.) */
export function loadRooms() {
  const rooms = readList(ROOMS_KEY) || seedRooms();
  const today = todayIso();
  const cleaned = rooms.map((r) => {
    if (!(r.active && r.checkOutDate && r.checkOutDate < today)) return r;
    closeStay(r.roomId, true); // the stay is kept as a checked-out guest (stayStore)
    return emptyRoom(r);
  });
  localStorage.setItem(ROOMS_KEY, JSON.stringify(cleaned));
  return cleaned;
}

export function saveRooms(rooms) {
  localStorage.setItem(ROOMS_KEY, JSON.stringify(rooms));
}

export const publicRoom = ({ password: _hidden, ...room }) => ({ ...room, occupied: Boolean(room.active) });

function saveSession(user) {
  sessionStorage.setItem(KEY, JSON.stringify(user));
  return user;
}

/** Returns a Promise of { ok: true, user } or { ok: false, message }. */
export async function login(username, password, role) {
  const name = username.trim().toLowerCase();

  if (isBackendEnabled()) {
    try {
      const result = await apiFetch('/api/auth/login', {
        method: 'POST',
        body: { username: name, password, role },
        auth: false,
      });
      setToken(result.token);
      return { ok: true, user: saveSession(result.user) };
    } catch (error) {
      return { ok: false, message: error.message };
    }
  }

  // Room login (patient tab): the room number (also "sr214"), or the guest's own name
  const meant = findAccount(username);
  const room = loadRooms().find((r) => r.roomId.toLowerCase() === (meant?.kind === 'room' ? meant.username.toLowerCase() : name));
  if (room) {
    if (role !== 'patient') {
      return room.active && room.password === password
        ? { ok: false, message: `This is the room account of a hotel guest: choose the Patient tab and sign in with room ${room.roomId}.` }
        : { ok: false, message: 'Wrong username or password.' };
    }
    if (!room.active || room.password !== password) {
      return { ok: false, message: room.active ? 'Wrong room number or password.' : 'This room account is not active. The hotel reception opens it when you check in.' };
    }
    return {
      ok: true,
      user: saveSession({
        username: room.roomId, roomId: room.roomId, name: room.guestName, role: 'patient', checkInId: room.checkInId,
        mustChangePassword: mustChange(room.roomId),
      }),
    };
  }

  const user = [...staffWithCurrentPasswords(), ...getLocalPatientAccounts()].find(
    (u) => u.username.toLowerCase() === name && u.password === password
  );
  if (!user) return { ok: false, message: 'Wrong username or password.' };
  if (user.role !== role) {
    return { ok: false, message: `This account is not a ${role} account.` };
  }
  const { password: _ignored, ...safeUser } = user;
  return { ok: true, user: saveSession({ ...safeUser, mustChangePassword: mustChange(user.username) }) };
}

export function logout() {
  sessionStorage.removeItem(KEY);
  clearToken();
}

export function getCurrentUser() {
  let user;
  try {
    user = JSON.parse(sessionStorage.getItem(KEY));
  } catch {
    return null;
  }
  // A guest whose room was checked out (or whose stay ended) is logged out automatically.
  if (user?.roomId && !isBackendEnabled()) {
    const room = loadRooms().find((r) => r.roomId === user.roomId);
    if (!room || !room.active || String(room.checkInId ?? '') !== String(user.checkInId ?? '')) {
      logout();
      return null;
    }
  }
  return user;
}

// Role helpers – used to show or hide pages and buttons
export function hasRole(...roles) {
  const user = getCurrentUser();
  return Boolean(user && roles.includes(user.role));
}

export const isDoctor = () => hasRole('doctor');
export const isNurse = () => hasRole('nurse');
export const isPatient = () => hasRole('patient');

// ---------- Rooms (doctor and nurse only look; the hotel opens and closes them: hotel.js) ----------

async function backend(call) {
  try {
    return { ok: true, ...(await call()) };
  } catch (error) {
    return { ok: false, message: error.message };
  }
}

/**
 * Every room, as the CLINIC sees it: { roomId, occupied, patientIds, guestCount, checkOutDate }. patientIds = the clinic's
 * patients in the room; the names of hotel guests who have not used the clinic are not shown (user decision, Dec 2026).
 */
export async function listRoomAccounts() {
  if (isBackendEnabled()) {
    const result = await backend(async () => ({ rooms: await apiFetch('/api/auth/room-accounts') }));
    return result.ok ? result.rooms : [];
  }
  return loadRooms().map((room) => {
    const inRoom = room.active ? guestsInRoom(room.roomId) : [];
    return {
      roomId: room.roomId, occupied: Boolean(room.active), checkOutDate: room.active ? room.checkOutDate : null,
      patientIds: inRoom.map((s) => s.patientId).filter((id) => id != null), guestCount: inRoom.length,
    };
  });
}

// Check-in, check-out, departure changes and employee accounts are made by the HOTEL: see hotel.js.

// =============================================================
//  Passwords (owner: Hagar). The clinic has no e-mail server, so:
//  1. "Forgot password?" on the login page sends a reset request (no login needed).
//  2. Who resets it (user decision, Dec 2026 – the clinic does not handle guest accounts):
//     guests and resort employees → the hotel reception (front desk page, own hotel's rooms only);
//     clinic staff (doctor / nurse) → the doctor, on the dashboard. The nurse resets nothing.
//     A temporary 6-digit password is given, shown once, to hand over in person or by phone.
//  3. The user signs in with it and must choose a new password first (/change-password).
//  Backend: /api/auth/change-password, /api/auth/password-reset-requests (doctor) and
//  /api/hotel/password-requests (hotel) – Flyway V11.
// =============================================================

export const RESET_REQUEST_SENT = 'Your request was sent. Guests and resort employees: the hotel reception calls you '
  + 'with a new password. Clinic staff: the doctor gives you a temporary password.';

const newTemporaryPassword = () => String(Math.floor(Math.random() * 1000000)).padStart(6, '0');

function readObject(key) {
  try {
    const saved = JSON.parse(localStorage.getItem(key));
    return saved && typeof saved === 'object' && !Array.isArray(saved) ? saved : {};
  } catch {
    return {};
  }
}

function staffWithCurrentPasswords() {
  const changed = readObject(STAFF_PASSWORDS_KEY);
  return DEMO_USERS.map((u) => (changed[u.username] ? { ...u, password: changed[u.username] } : u));
}

const mustChange = (username) => (readList(MUST_CHANGE_KEY) || []).includes(String(username).toLowerCase());

export function setMustChange(username, on) {
  const name = String(username).toLowerCase();
  const list = (readList(MUST_CHANGE_KEY) || []).filter((u) => u !== name);
  localStorage.setItem(MUST_CHANGE_KEY, JSON.stringify(on ? [...list, name] : list));
}

/** Demo mode: every account that can sign in now – { username, name, role, password, kind }. */
function localAccounts() {
  const rooms = loadRooms().filter((r) => r.active).map((r) => ({
    username: r.roomId, name: r.guestName, role: 'patient', password: r.password, kind: 'room', checkInId: r.checkInId,
  }));
  const staff = staffWithCurrentPasswords().map((u) => ({ ...u, kind: 'staff' }));
  const phones = getLocalPatientAccounts().map((u) => ({ ...u, kind: 'phone' }));
  return [...staff, ...rooms, ...phones];
}

/** Demo mode: store a new password for the account (temporary = must change at the next sign-in). */
function storeLocalPassword(account, password, temporary) {
  if (account.kind === 'staff') {
    localStorage.setItem(STAFF_PASSWORDS_KEY, JSON.stringify({ ...readObject(STAFF_PASSWORDS_KEY), [account.username]: password }));
  } else if (account.kind === 'room') {
    const rooms = loadRooms();
    rooms.find((r) => r.roomId === account.username).password = password;
    saveRooms(rooms);
  } else {
    const accounts = getLocalPatientAccounts();
    accounts.find((a) => a.username === account.username).password = password;
    localStorage.setItem(PATIENT_ACCOUNTS_KEY, JSON.stringify(accounts));
  }
  setMustChange(account.username, temporary);
}

const findLocalAccount = (username) => {
  const name = String(username || '').trim().toLowerCase();
  return localAccounts().find((a) => a.username.toLowerCase() === name);
};

/**
 * Sign-in and "Forgot password?": the account someone means – a username, a room written as "SR-214", "sr 214" or "SR214",
 * or a checked-in guest's own name (guests often do not remember their room number). Same rules as the backend.
 */
function findAccount(typed) {
  const key = String(typed || '').trim().replace(/\s+/g, ' ').toLowerCase();
  const room = key.replace(/^([a-z]+)[\s-]*(\d+)$/, '$1-$2');
  const accounts = localAccounts();
  return accounts.find((a) => a.username.toLowerCase() === key)
    || accounts.find((a) => a.username.toLowerCase() === room)
    // the own name of anybody in a room (several guests share it)
    || accounts.find((a) => a.kind === 'room' && guestsInRoom(a.username)
      .some((s) => String(s.guestName || '').trim().replace(/\s+/g, ' ').toLowerCase() === key));
}

/** The logged-in user chooses a new password. Returns { ok } or { ok: false, message }. */
export async function changePassword(currentPassword, newPassword) {
  if (!newPassword || newPassword.length < 4) return { ok: false, message: 'The new password needs at least 4 characters.' };
  if (currentPassword === newPassword) return { ok: false, message: 'Choose a password different from the current one.' };
  const me = getCurrentUser();
  if (!me) return { ok: false, message: 'Please sign in again.' };

  if (isBackendEnabled()) {
    const result = await backend(() => apiFetch('/api/auth/change-password', {
      method: 'POST', body: { currentPassword, newPassword },
    }));
    if (result.ok) saveSession({ ...me, mustChangePassword: false });
    return result;
  }

  const account = findLocalAccount(me.username);
  if (!account || account.password !== currentPassword) return { ok: false, message: 'The current password is not correct.' };
  storeLocalPassword(account, newPassword, false);
  saveSession({ ...me, mustChangePassword: false });
  return { ok: true };
}

const daysApart = (a, b) => Math.abs(new Date(`${a}T12:00:00`) - new Date(`${b}T12:00:00`)) / 86400000;

/** "+49 151 2233 4455", "0049151…" and "0151 22334455" are the same phone: the last 9 digits are compared. */
const lastDigits = (phone) => String(phone || '').replace(/\D/g, '').slice(-9);
export const samePhone = (onRecord, typed) => lastDigits(onRecord).length >= 7 && lastDigits(onRecord) === lastDigits(typed);

/** The phone the hotel has for the room: the main guest's. */
const roomPhone = (account) => guestsInRoom(account.username).find((s) => s.phone)?.phone || null;

/**
 * A room guest proves who they are (same rules as PasswordController.provesIdentity): a phone number given to the
 * hotel for this room and the check-in date (one day either way – arrivals after midnight). So a guest who already left
 * cannot ask for the room of the next guests. Staff: the doctor knows them in person. Phone accounts: the login IS the phone.
 */
function provesIdentity(account, { phone, checkInDate }) {
  if (account.kind !== 'room') return true;
  if (!checkInDate) return false;
  return guestsInRoom(account.username)
    .some((s) => s.phone && samePhone(s.phone, phone) && daysApart(s.arrivalDate, checkInDate) <= 1);
}

/**
 * "Forgot password?" – no login needed. Room guests add { phone, checkInDate } (the phone given to the hotel, yyyy-mm-dd).
 * Always the same answer – also for wrong details – so nobody can find out which accounts exist. Returns { ok, message }.
 */
export async function requestPasswordReset(username, identity = {}) {
  if (!String(username || '').trim()) return { ok: false, message: 'Enter your username or room number.' };
  const { phone = '', checkInDate = '' } = identity;
  if (isBackendEnabled()) {
    return backend(() => apiFetch('/api/auth/password-reset-requests', {
      method: 'POST', body: { username: username.trim(), phone: phone || null, checkInDate: checkInDate || null }, auth: false,
    }));
  }
  const account = findAccount(username);
  // a room guest with wrong details is told so (same rule and text as PasswordController)
  const isRoom = account ? account.kind === 'room' : Boolean(phone || checkInDate);
  if (isRoom && !(account && provesIdentity(account, { phone, checkInDate }))) return { ok: false, message: RESET_NO_MATCH };
  const requests = readList(RESET_REQUESTS_KEY) || [];
  if (account && !requests.some((r) => r.username === account.username)) {
    requests.push({
      id: Date.now(), username: account.username, name: account.name, role: account.role, requestedAt: new Date().toISOString(),
      checkInId: account.checkInId ?? null, identityChecked: account.kind === 'room',
      phone: account.kind === 'phone' ? account.username : account.kind === 'room' ? roomPhone(account) : null,
    });
    localStorage.setItem(RESET_REQUESTS_KEY, JSON.stringify(requests));
    window.dispatchEvent(new Event(RESET_REQUESTS_CHANGED));
  }
  return { ok: true, message: RESET_REQUEST_SENT };
}

/**
 * Same rule as PasswordController: the doctor resets clinic staff; the hotel resets guests and employees
 * (a reception only rooms of its own hotel, e.g. SR-214 for "SR"); the nurse resets nothing.
 */
const mayReset = (me, request) => {
  if (!me) return false;
  if (me.role === 'doctor') return request.role === 'doctor' || request.role === 'nurse';
  if (me.role !== 'hotel' || request.role !== 'patient') return false;
  const room = /^[A-Z]{2}-\d+$/i.test(request.username);
  return !room || !me.hotelCode || String(request.username).toUpperCase().startsWith(`${me.hotelCode}-`);
};
const resetUrl = () => (getCurrentUser()?.role === 'hotel' ? '/api/hotel/password-requests' : '/api/auth/password-reset-requests');

/** Waiting reset requests this staff member may handle (oldest first). */
export async function listPasswordResetRequests() {
  if (isBackendEnabled()) {
    const role = getCurrentUser()?.role;
    if (role !== 'doctor' && role !== 'hotel') return [];
    const result = await backend(async () => ({ list: await apiFetch(resetUrl()) }));
    return result.ok ? result.list : [];
  }
  const me = getCurrentUser();
  return (readList(RESET_REQUESTS_KEY) || []).filter((r) => mayReset(me, r) && stillSameGuest(r));
}

/** A request of guests who have left (or whose room has new guests now) is no longer valid. */
function stillSameGuest(request) {
  if (request.role !== 'patient') return true;
  const account = findLocalAccount(request.username);
  if (!account) return false;
  return account.kind !== 'room' || String(account.checkInId ?? '') === String(request.checkInId ?? '');
}

/** Reset: a temporary 6-digit password, shown once. Returns { ok, username, name, temporaryPassword }. */
/** Hotel reception: reject a request (the details did not convince them) – nothing is changed. */
export async function rejectResetRequest(requestId) {
  if (!isBackendEnabled()) return { ok: false, message: 'Rejecting needs the clinic server.' };
  return backend(() => apiFetch(`${resetUrl()}/${requestId}/reject`, { method: 'POST' }));
}

export async function resetPassword(requestId) {
  if (isBackendEnabled()) {
    return backend(() => apiFetch(`${resetUrl()}/${requestId}/reset`, { method: 'POST' }));
  }
  const me = getCurrentUser();
  const requests = readList(RESET_REQUESTS_KEY) || [];
  const request = requests.find((r) => String(r.id) === String(requestId));
  if (!request) return { ok: false, message: 'This request was already handled.' };
  if (!mayReset(me, request)) {
    return { ok: false, message: me?.role === 'doctor' ? 'Guest and employee passwords are reset by the hotel reception.'
      : 'This request belongs to another hotel or to clinic staff.' };
  }
  const account = findLocalAccount(request.username);
  if (!account || !stillSameGuest(request)) {
    localStorage.setItem(RESET_REQUESTS_KEY, JSON.stringify(requests.filter((r) => r !== request)));
    return { ok: false, message: 'This guest has checked out – the request was closed.' };
  }

  const temporaryPassword = newTemporaryPassword();
  storeLocalPassword(account, temporaryPassword, true);
  localStorage.setItem(RESET_REQUESTS_KEY, JSON.stringify(requests.filter((r) => r !== request)));
  return { ok: true, username: account.username, name: account.name, temporaryPassword };
}

/**
 * Forgot password by e-mail (room guests, no reception visit). Step 1: room + date of birth + passport / ID → a 6-digit
 * code goes to the e-mail the hotel saved at check-in (same answer whether the details matched or not).
 * Step 2: code + new password. Needs the clinic server (no demo mode). Returns { ok, message }.
 */
const EMAIL_RESET_OFFLINE = { ok: false, message: 'Forgot password by e-mail needs the clinic server. Please ask the hotel reception.' };

export async function requestResetCode({ roomId, dateOfBirth, document }) {
  if (!isBackendEnabled()) return EMAIL_RESET_OFFLINE;
  return backend(() => apiFetch('/api/auth/forgot-password', {
    method: 'POST', body: { roomId: String(roomId || '').trim(), dateOfBirth, document: String(document || '').trim() }, auth: false,
  }));
}

export async function confirmResetCode({ roomId, code, newPassword }) {
  if (!isBackendEnabled()) return EMAIL_RESET_OFFLINE;
  return backend(() => apiFetch('/api/auth/forgot-password/confirm', {
    method: 'POST', body: { roomId: String(roomId || '').trim(), code: String(code || '').trim(), newPassword }, auth: false,
  }));
}
