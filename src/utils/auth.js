// =============================================================
//  Login, logout and roles (owner: Hagar).
//  Roles: doctor, nurse, patient (TA comment 1).
//
//  Patients log in with their ROOM (doctor's feedback): every hotel room has one
//  permanent account, e.g. SR-214 (hotel code + room). The nurse checks the guest in
//  (links the patient + sets a password); at check-out – or automatically after the
//  departure day – the account is switched off and the guest link is reset to null.
//  Staff patients (no hotel room) keep a phone-number account.
//
//  - With REACT_APP_API_URL set: the backend (/api/auth/...), JWT token.
//  - Without it (demo mode): the demo accounts and rooms below, kept in this browser.
//  The logged-in user is kept in sessionStorage: a refresh keeps you logged in,
//  closing the browser logs you out (safer on a shared clinic computer).
// =============================================================
import { apiFetch, isBackendEnabled, setToken, clearToken } from './api';

const KEY = 'resortClinicUser';
const PATIENT_ACCOUNTS_KEY = 'resortClinicPatientAccounts';
const ROOMS_KEY = 'resortClinicRoomAccounts';
const STAFF_PASSWORDS_KEY = 'resortClinicStaffPasswords'; // demo mode: changed staff passwords
const MUST_CHANGE_KEY = 'resortClinicMustChangePassword'; // demo mode: usernames with a temporary password
const RESET_REQUESTS_KEY = 'resortClinicPasswordResetRequests';
/** Fired when a reset request is sent or handled (the top-bar badge and the requests panel listen). */
export const RESET_REQUESTS_CHANGED = 'password-reset-requests-changed';

// Demo staff accounts, password 1234 (same as the backend demo users, Flyway V2).
export const DEMO_USERS = [
  { username: 'doctor', password: '1234', name: 'Dr. Mena', role: 'doctor' },
  { username: 'nurse', password: '1234', name: 'Nurse Mona Ali', role: 'nurse' },
];

// Demo login per tab (the patient demo is the guest checked in to room SR-214)
export const DEMO_LOGINS = { doctor: 'doctor', nurse: 'nurse', patient: 'SR-214' };

export const ROLE_LABELS = { doctor: 'Doctor', nurse: 'Nurse', patient: 'Patient' };

// Where each role lands after login
export const homePathFor = (role) => (role === 'patient' ? '/portal' : '/dashboard');

const todayIso = () => new Date().toISOString().slice(0, 10);
const inDays = (n) => {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return d.toISOString().slice(0, 10);
};
const normalRoom = (roomId) => String(roomId || '').trim().toUpperCase();

function readList(key) {
  try {
    const saved = JSON.parse(localStorage.getItem(key));
    return Array.isArray(saved) ? saved : null;
  } catch {
    return null;
  }
}

const getLocalPatientAccounts = () => readList(PATIENT_ACCOUNTS_KEY) || [];

// ---------- Room accounts (demo mode) – same rooms as the backend migration V10 ----------

const seedRooms = () => [
  { roomId: 'SR-214', patientId: 1, guestName: 'Anna Müller', password: '1234', checkOutDate: inDays(365), active: true },
  ...['SR-220', 'SR-412', 'CB-108', 'CB-119', 'DR-101'].map((roomId) => ({
    roomId, patientId: null, guestName: null, password: null, checkOutDate: null, active: false,
  })),
];

const emptyRoom = (room) => ({ ...room, patientId: null, guestName: null, password: null, checkOutDate: null, active: false });

/** Rooms whose departure day has passed are checked out automatically. */
function loadRooms() {
  const rooms = readList(ROOMS_KEY) || seedRooms();
  const today = todayIso();
  const cleaned = rooms.map((r) => (r.active && r.checkOutDate && r.checkOutDate < today ? emptyRoom(r) : r));
  localStorage.setItem(ROOMS_KEY, JSON.stringify(cleaned));
  return cleaned;
}

function saveRooms(rooms) {
  localStorage.setItem(ROOMS_KEY, JSON.stringify(rooms));
}

const publicRoom = ({ password: _hidden, ...room }) => ({ ...room, occupied: Boolean(room.active && room.patientId) });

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
      return { ok: false, message: room.active ? 'Wrong room number or password.' : 'This room account is not active. Please ask the clinic at check-in.' };
    }
    return {
      ok: true,
      user: saveSession({
        username: room.roomId, roomId: room.roomId, name: room.guestName, role: 'patient', patientId: room.patientId,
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
    if (!room || !room.active || String(room.patientId) !== String(user.patientId)) {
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

// ---------- Room check-in / check-out (nurse) – all return Promises ----------

async function backend(call) {
  try {
    return { ok: true, ...(await call()) };
  } catch (error) {
    return { ok: false, message: error.message };
  }
}

/** Every room: { roomId, occupied, patientId, guestName, checkOutDate }. */
export async function listRoomAccounts() {
  if (isBackendEnabled()) {
    const result = await backend(async () => ({ rooms: await apiFetch('/api/auth/room-accounts') }));
    return result.ok ? result.rooms : [];
  }
  return loadRooms().map(publicRoom);
}

/**
 * Check-in: link the guest to the room and set the password chosen at the desk
 * (empty password = the clinic generates a temporary 6-digit one).
 * Returns { ok, roomId, temporaryPassword? } or { ok: false, message }.
 */
export async function checkInRoom(roomId, { patient, password = '', checkOutDate }) {
  const id = normalRoom(roomId);
  if (password && password.length < 4) return { ok: false, message: 'The password needs at least 4 characters.' };
  if (!checkOutDate) return { ok: false, message: 'Enter the check-out date.' };
  if (checkOutDate < todayIso()) return { ok: false, message: 'The check-out date is in the past.' };

  if (isBackendEnabled()) {
    return backend(() => apiFetch(`/api/auth/room-accounts/${encodeURIComponent(id)}/check-in`, {
      method: 'POST',
      body: { patientId: patient.id, password: password || null, checkOutDate },
    }));
  }

  const rooms = loadRooms();
  const room = rooms.find((r) => r.roomId === id);
  if (!room) return { ok: false, message: `Unknown room ${id}.` };
  if (room.active) return { ok: false, message: `Room ${id} is occupied – check the previous guest out first.` };
  const elsewhere = rooms.find((r) => r.active && String(r.patientId) === String(patient.id));
  if (elsewhere) return { ok: false, message: `${patient.name} is already checked in to room ${elsewhere.roomId}.` };

  const temporaryPassword = password ? null : String(Math.floor(Math.random() * 1000000)).padStart(6, '0');
  setMustChange(id, false);
  // Demo mode only: kept in this browser. With the backend the password is stored as a BCrypt hash.
  Object.assign(room, {
    patientId: patient.id, guestName: patient.name, password: password || temporaryPassword, checkOutDate, active: true,
  });
  saveRooms(rooms);
  return { ok: true, roomId: id, guestName: patient.name, checkOutDate, temporaryPassword };
}

/** Check-out: account off, guest link back to null, password cleared. */
export async function checkOutRoom(roomId) {
  const id = normalRoom(roomId);
  if (isBackendEnabled()) {
    return backend(() => apiFetch(`/api/auth/room-accounts/${encodeURIComponent(id)}/check-out`, { method: 'POST' }));
  }
  const rooms = loadRooms();
  const index = rooms.findIndex((r) => r.roomId === id);
  if (index < 0) return { ok: false, message: `Unknown room ${id}.` };
  rooms[index] = emptyRoom(rooms[index]);
  saveRooms(rooms);
  return { ok: true, roomId: id };
}

/**
 * Staff patients (no hotel room) get a phone-number account:
 * username = phone number (no spaces), temporary 6-digit password.
 * Returns a Promise of { ok, username, temporaryPassword } or { ok: false, message }.
 */
export async function createPatientAccount(patient) {
  if (isBackendEnabled()) {
    return backend(() => apiFetch('/api/auth/patient-accounts', { method: 'POST', body: { patientId: patient.id } }));
  }

  const username = (patient.phone || '').replace(/\s+/g, '');
  if (!username) return { ok: false, message: 'The patient needs a phone number first.' };

  const accounts = getLocalPatientAccounts();
  if (accounts.some((a) => String(a.patientId) === String(patient.id))) {
    return { ok: false, message: 'This patient already has an account.' };
  }
  if ([...DEMO_USERS, ...accounts].some((a) => a.username === username)) {
    return { ok: false, message: 'An account with this phone number already exists.' };
  }

  const temporaryPassword = String(Math.floor(Math.random() * 1000000)).padStart(6, '0');
  // Demo mode only: kept in this browser. With the backend the password is stored as a BCrypt hash.
  accounts.push({ username, password: temporaryPassword, name: patient.name, role: 'patient', patientId: patient.id });
  localStorage.setItem(PATIENT_ACCOUNTS_KEY, JSON.stringify(accounts));
  return { ok: true, username, temporaryPassword };
}

// =============================================================
//  Passwords (owner: Hagar). The clinic has no e-mail server, so:
//  1. "Forgot password?" on the login page sends a reset request (no login needed).
//  2. The doctor (every account) or the nurse (guest / patient accounts) resets it on the
//     dashboard and gets a temporary 6-digit password, shown once, to hand over in person.
//  3. The user signs in with it and must choose a new password first (/change-password).
//  Backend: /api/auth/change-password and /api/auth/password-reset-requests (Flyway V11).
// =============================================================

export const RESET_REQUEST_SENT = 'Your request was sent to the clinic. Staff: the doctor gives you a temporary password. '
  + 'Guests: the nurse on duty gives you a new room password.';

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

function setMustChange(username, on) {
  const name = String(username).toLowerCase();
  const list = (readList(MUST_CHANGE_KEY) || []).filter((u) => u !== name);
  localStorage.setItem(MUST_CHANGE_KEY, JSON.stringify(on ? [...list, name] : list));
}

/** Demo mode: every account that can sign in now – { username, name, role, password, kind }. */
function localAccounts() {
  const rooms = loadRooms().filter((r) => r.active).map((r) => ({
    username: r.roomId, name: r.guestName, role: 'patient', password: r.password, kind: 'room',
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
    || accounts.find((a) => a.kind === 'room' && String(a.name || '').trim().replace(/\s+/g, ' ').toLowerCase() === key);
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

/**
 * "Forgot password?" – no login needed. Always the same answer, so nobody can find out
 * which usernames exist. Returns { ok, message }.
 */
export async function requestPasswordReset(username) {
  if (!String(username || '').trim()) return { ok: false, message: 'Enter your username or room number.' };
  if (isBackendEnabled()) {
    return backend(() => apiFetch('/api/auth/password-reset-requests', {
      method: 'POST', body: { username: username.trim() }, auth: false,
    }));
  }
  const account = findAccount(username);
  const requests = readList(RESET_REQUESTS_KEY) || [];
  if (account && !requests.some((r) => r.username === account.username)) {
    requests.push({
      id: Date.now(), username: account.username, name: account.name, role: account.role, requestedAt: new Date().toISOString(),
    });
    localStorage.setItem(RESET_REQUESTS_KEY, JSON.stringify(requests));
    window.dispatchEvent(new Event(RESET_REQUESTS_CHANGED));
  }
  return { ok: true, message: RESET_REQUEST_SENT };
}

/** The doctor may reset every account, the nurse only guest / patient accounts. */
const mayReset = (staffRole, accountRole) => staffRole === 'doctor' || accountRole === 'patient';

/** Waiting reset requests this staff member may handle (oldest first). */
export async function listPasswordResetRequests() {
  if (isBackendEnabled()) {
    const result = await backend(async () => ({ list: await apiFetch('/api/auth/password-reset-requests') }));
    return result.ok ? result.list : [];
  }
  const me = getCurrentUser();
  return (readList(RESET_REQUESTS_KEY) || []).filter((r) => me && mayReset(me.role, r.role));
}

/** Reset: a temporary 6-digit password, shown once. Returns { ok, username, name, temporaryPassword }. */
export async function resetPassword(requestId) {
  if (isBackendEnabled()) {
    return backend(() => apiFetch(`/api/auth/password-reset-requests/${requestId}/reset`, { method: 'POST' }));
  }
  const me = getCurrentUser();
  const requests = readList(RESET_REQUESTS_KEY) || [];
  const request = requests.find((r) => String(r.id) === String(requestId));
  if (!request) return { ok: false, message: 'This request was already handled.' };
  if (!me || !mayReset(me.role, request.role)) return { ok: false, message: 'Only the doctor can reset a staff password.' };
  const account = findLocalAccount(request.username);
  if (!account) return { ok: false, message: 'This account cannot sign in any more.' };

  const temporaryPassword = newTemporaryPassword();
  storeLocalPassword(account, temporaryPassword, true);
  localStorage.setItem(RESET_REQUESTS_KEY, JSON.stringify(requests.filter((r) => r !== request)));
  return { ok: true, username: account.username, name: account.name, temporaryPassword };
}
