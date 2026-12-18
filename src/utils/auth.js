// =============================================================
//  Login, logout and roles (owner: Hagar).
//  Roles: doctor, nurse, patient (TA comment 1).
//
//  - With REACT_APP_API_URL set: POST /api/auth/login on the backend (JWT token).
//  - Without it (demo mode): the demo accounts below.
//  The logged-in user is kept in sessionStorage: a refresh keeps you logged in,
//  closing the browser logs you out (safer on a shared clinic computer).
// =============================================================
import { apiFetch, isBackendEnabled, setToken, clearToken } from './api';

const KEY = 'resortClinicUser';
const PATIENT_ACCOUNTS_KEY = 'resortClinicPatientAccounts';

// Demo accounts, all with password 1234 (same as the backend demo users, Flyway V2 + V10).
export const DEMO_USERS = [
  { username: 'doctor', password: '1234', name: 'Dr. Mena', role: 'doctor' },
  { username: 'nurse', password: '1234', name: 'Nurse Mona Ali', role: 'nurse' },
  { username: 'patient', password: '1234', name: 'Anna Müller', role: 'patient', patientId: 1 },
];

export const ROLE_LABELS = { doctor: 'Doctor', nurse: 'Nurse', patient: 'Patient' };

// Where each role lands after login
export const homePathFor = (role) => (role === 'patient' ? '/portal' : '/dashboard');

function getLocalPatientAccounts() {
  try {
    const saved = JSON.parse(localStorage.getItem(PATIENT_ACCOUNTS_KEY));
    return Array.isArray(saved) ? saved : [];
  } catch {
    return [];
  }
}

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

  const user = [...DEMO_USERS, ...getLocalPatientAccounts()].find(
    (u) => u.username.toLowerCase() === name && u.password === password
  );
  if (!user) return { ok: false, message: 'Wrong username or password.' };
  if (user.role !== role) {
    return { ok: false, message: `This account is not a ${role} account.` };
  }
  const { password: _ignored, ...safeUser } = user;
  return { ok: true, user: saveSession(safeUser) };
}

export function logout() {
  sessionStorage.removeItem(KEY);
  clearToken();
}

export function getCurrentUser() {
  try {
    return JSON.parse(sessionStorage.getItem(KEY));
  } catch {
    return null;
  }
}

// Role helpers – used to show or hide pages and buttons
export function hasRole(...roles) {
  const user = getCurrentUser();
  return Boolean(user && roles.includes(user.role));
}

export const isDoctor = () => hasRole('doctor');
export const isNurse = () => hasRole('nurse');
export const isPatient = () => hasRole('patient');
export const isStaff = () => hasRole('doctor', 'nurse');

/**
 * The nurse creates the patient's limited account at registration:
 * username = phone number (no spaces), temporary 6-digit password.
 * Returns a Promise of { ok, username, temporaryPassword } or { ok: false, message }.
 */
export async function createPatientAccount(patient) {
  if (isBackendEnabled()) {
    try {
      const created = await apiFetch('/api/auth/patient-accounts', {
        method: 'POST',
        body: { patientId: patient.id },
      });
      return { ok: true, ...created };
    } catch (error) {
      return { ok: false, message: error.message };
    }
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
