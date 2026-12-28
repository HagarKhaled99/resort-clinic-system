// =============================================================
//  One place for every call to the Spring Boot backend (owner: Hagar).
//
//  The backend is used only when REACT_APP_API_URL is set, e.g. in ".env.local":
//      REACT_APP_API_URL=http://localhost:8080
//  Without it the app runs in demo mode (data in the browser), so the
//  frontend still works when the backend is not running.
// =============================================================

const TOKEN_KEY = 'resortClinicToken';

export const getApiUrl = () => (process.env.REACT_APP_API_URL || '').replace(/\/+$/, '');
export const isBackendEnabled = () => Boolean(getApiUrl());

// The JWT token lives in sessionStorage, like the user: closing the browser logs out. "Keep me signed in" (doctor /
// nurse on their own phone) keeps it in localStorage instead, so an emergency alert never waits for a login.
const REMEMBER_KEY = 'resortClinicRemember';
export const remembers = () => localStorage.getItem(REMEMBER_KEY) === '1';
export const setRemember = (on) => (on ? localStorage.setItem(REMEMBER_KEY, '1') : localStorage.removeItem(REMEMBER_KEY));
export const sessionStore = () => (remembers() ? localStorage : sessionStorage);
export const getToken = () => sessionStorage.getItem(TOKEN_KEY) || localStorage.getItem(TOKEN_KEY);
export const setToken = (token) => {
  keepIdentity(null); // a new sign-in asks for the PIN again
  sessionStore().setItem(TOKEN_KEY, token);
};
export const clearToken = () => {
  sessionStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(TOKEN_KEY);
  actingPatientId = null;
  identityToken = null;
  keepIdentity(null);
};

// A room login is shared by everybody in the room: the portal says for whom a change is made (a parent booking for a
// child, for example). Sent as X-Patient-Id; the backend checks that this person is in the room (CurrentUserService).
let actingPatientId = null;
export const setActingPatient = (patientId) => { actingPatientId = patientId == null ? null : String(patientId); };

// G2: before the portal READS anybody's records, that person enters their own PIN. The backend answers with a 30-minute
// identity token, sent as X-Identity-Token (kept only in memory: a reload asks for the PIN again). Somebody alone behind
// the login enters it once per sign-in: their identity is kept as long as the login (keepIdentity).
const IDENTITY_KEY = 'resortClinicIdentity';
export function keepIdentity(identity) {
  sessionStorage.removeItem(IDENTITY_KEY);
  localStorage.removeItem(IDENTITY_KEY);
  if (identity) sessionStore().setItem(IDENTITY_KEY, JSON.stringify(identity));
}
export function keptIdentity() {
  try {
    return JSON.parse(sessionStorage.getItem(IDENTITY_KEY) || localStorage.getItem(IDENTITY_KEY));
  } catch {
    return null;
  }
}
let identityToken = null;
export const setIdentityToken = (token) => { identityToken = token || null; };

export class ApiError extends Error {
  constructor(message, status) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
  }
}

const parseJson = (text) => {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
};

// No button may wait forever: after two minutes without an answer the call ends with a message.
export const ANSWER_WITHIN_MS = 2 * 60 * 1000;
const NO_ANSWER = 'The server did not answer in time. Please try again.';

/**
 * apiFetch('/api/patients')                                  -> GET with the token
 * apiFetch('/api/patients', { method: 'POST', body: {...} }) -> JSON body
 * apiFetch('/api/auth/login', { ..., auth: false })          -> no token
 * apiFetch('/api/intake-scans', { method: 'POST', body: formData }) -> file upload (multipart)
 * Throws ApiError with the backend's message (e.g. "Wrong username or password.").
 */
export async function apiFetch(path, { method = 'GET', body, auth = true } = {}) {
  const isForm = typeof FormData !== 'undefined' && body instanceof FormData;
  const headers = isForm ? {} : { 'Content-Type': 'application/json' }; // the browser sets the multipart boundary
  const token = getToken();
  if (auth && token) headers.Authorization = `Bearer ${token}`;
  if (auth && actingPatientId) headers['X-Patient-Id'] = actingPatientId;
  if (auth && identityToken) headers['X-Identity-Token'] = identityToken;

  const stop = new AbortController();
  const timer = setTimeout(() => stop.abort(), ANSWER_WITHIN_MS);
  let response;
  let text;
  try {
    response = await fetch(`${getApiUrl()}${path}`, {
      method,
      headers,
      body: body === undefined || isForm ? body : JSON.stringify(body),
      signal: stop.signal,
    });
    text = response.status === 204 ? '' : await response.text();
  } catch {
    throw new ApiError(stop.signal.aborted ? NO_ANSWER : 'Cannot reach the server. Is the backend running?', 0);
  } finally {
    clearTimeout(timer);
  }

  const data = text ? parseJson(text) : null;

  if (!response.ok) {
    throw new ApiError((data && data.message) || `Request failed (${response.status}).`, response.status);
  }
  return data;
}

/** A document from the backend, with the same login headers: as = "text" (HTML) or "blob" (PDF). */
export async function fetchFile(path, as) {
  const headers = { Authorization: `Bearer ${getToken()}` };
  if (actingPatientId) headers['X-Patient-Id'] = actingPatientId;
  if (identityToken) headers['X-Identity-Token'] = identityToken;
  let response;
  try {
    response = await fetch(`${getApiUrl()}${path}`, { headers });
  } catch {
    throw new ApiError('Cannot reach the server. Is the backend running?', 0);
  }
  if (!response.ok) throw new ApiError(parseJson(await response.text())?.message || `Request failed (${response.status}).`, response.status);
  return response[as]();
}

// ---------- Shared by the stores that load their data from the database ----------
export const DATA_CHANGED = 'clinic-data-changed';
export const SYNC_ERROR = 'clinic-sync-error';

/** A store got new data from the database: pages that use useClinicData() draw again. */
export const notifyDataChanged = () => window.dispatchEvent(new Event(DATA_CHANGED));

/** Loading or saving failed: the Layout shows the message (e.g. "Cannot reach the server."). */
export const notifySyncError = (error) =>
  window.dispatchEvent(new CustomEvent(SYNC_ERROR, { detail: error?.message || String(error) }));

/** "2026-12-04T10:15:00" -> { date: "2026-12-04", time: "10:15" } */
export const splitDateTime = (value) => {
  const text = String(value || '');
  return { date: text.slice(0, 10), time: text.slice(11, 16) };
};
