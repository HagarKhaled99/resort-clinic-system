// =============================================================
//  emergencyStorage – all emergency reports (owner: Salma).
//  Nurses, patients and guests (login page) report – the doctor only RECEIVES.
//  Every report – nurse, patient or guest – goes straight to the doctor (Sent).
//  Clinical feedback (Dec 2026): the nurse does not approve or decline reports – the doctor decides.
//  Only the doctor moves an alert forward: Sent -> Acknowledged -> On the Way -> Completed,
//    or answers "not an emergency": Sent -> Declined + his advice for the patient.
//  Reports are never deleted, only completed. Each step stores the time and who did it.
//  With REACT_APP_API_URL set, reports are also sent to POST /api/emergencies.
// =============================================================
import { emergencyAlerts } from '../data/mockData';
import { apiFetch, isBackendEnabled, notifyDataChanged, splitDateTime } from './api';
import { getCurrentUser } from './auth';
import { localISO } from './dates';

const STORAGE_KEY = 'resortClinicEmergencyAlerts';

// The doctor's steps. Instead of acknowledging a report he may answer "not an emergency" ('Declined').
export const EMERGENCY_STATUSES = ['Sent', 'Acknowledged', 'On the Way', 'Completed'];
export const DECLINED = 'Declined';
export const NOT_AN_EMERGENCY = 'Not an emergency – answered by the doctor';
// Old reports saved in this browser before Dec 2026 may still wait for the nurse: they go to the doctor now.
const OLD_WAITING_FOR_NURSE = 'Waiting for nurse';
// Older saves in this browser: the nurse's waiting status, and the advice under its old names (nurseAdvice/reviewedBy).
const upToDate = ({ nurseAdvice, reviewedBy, ...alert }) => ({
  ...alert,
  doctorAdvice: alert.doctorAdvice ?? nurseAdvice ?? '',
  ...(alert.declinedBy || reviewedBy ? { declinedBy: alert.declinedBy || reviewedBy } : {}),
  status: alert.status === OLD_WAITING_FOR_NURSE ? 'Sent' : alert.status,
});

export const EMERGENCY_TYPES = [
  'Near drowning', 'Fall / injury', 'Allergic reaction', 'Breathing difficulty',
  'Chest pain', 'Unconscious person', 'Heat stroke', 'Medical emergency', 'Other',
];

export function getEmergencyAlerts() {
  try {
    const saved = localStorage.getItem(STORAGE_KEY);
    if (saved) {
      const parsed = JSON.parse(saved);
      if (Array.isArray(parsed)) return parsed.map(upToDate);
    }
  } catch (error) {
    console.error('Could not load emergency alerts:', error);
  }

  // Keep the existing demo alerts and convert their old statuses.
  return emergencyAlerts.map((alert) => ({
    ...alert,
    description: alert.description || alert.details || '',
    reporterRole: 'nurse',
    status: alert.status === 'Resolved' ? 'Completed' : 'Sent',
    history: [],
  }));
}

export function saveEmergencyAlerts(alerts) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(alerts));
  // let other open pages (e.g. the doctor's banner) know immediately
  window.dispatchEvent(new Event('emergency-alerts-changed'));
}

/** For the doctor: sent to him and not completed (or answered) yet. */
export const isActive = (alert) => ['Sent', 'Acknowledged', 'On the Way'].includes(alert.status);

/** Everything the doctor receives: every report; declined ones are those he answered "not an emergency". */
export const isForDoctor = (alert) => EMERGENCY_STATUSES.includes(alert.status) || alert.status === DECLINED;

export function getActiveEmergencies() {
  return getEmergencyAlerts().filter(isActive);
}

/** A patient's own reports (with the status and the doctor's answer). patientId: one patient, or a list. */
export function getReportsOfPatient(patientId) {
  const ids = [].concat(patientId ?? []).map(String);
  return getEmergencyAlerts().filter((a) => a.reporterPatientId != null && ids.includes(String(a.reporterPatientId)));
}

/**
 * New report. Type and location are mandatory.
 * reporterRole: 'nurse' | 'doctor' | 'patient' | 'guest' – patients and guests are marked
 * "reported by patient" so the doctor knows the source. reporterPatientId links a patient's report
 * to her/his record (not to the login name: a room account is used by the next guest after check-out).
 * Returns { ok: true, alert } or { ok: false, message }.
 */
/** The checks of a new report (the same in demo mode and with the backend). Returns '' or the message. */
function checkReport({ type, location, photo }) {
  if (!String(type || '').trim()) return 'Choose the type of emergency.';
  if (!String(location || '').trim()) return 'Enter the location (hotel, room or area).';
  // The photo is optional (nothing to photograph in chest pain or low sugar, and it must never hold up
  // a report); when one is sent it must be an image.
  if (photo && !String(photo).startsWith('data:image/')) return 'The photo must be an image.';
  return '';
}

/** The optional position on the map; without one the written place counts (MANUAL). */
const positionOf = ({ latitude = null, longitude = null, accuracy = null, address = '', locationSource } = {}) => (
  latitude == null || longitude == null
    ? { latitude: null, longitude: null, accuracy: null, address: '', locationSource: 'MANUAL' }
    : { latitude, longitude, accuracy: accuracy ?? null, address: address || '', locationSource: locationSource || 'MAP' });

// ---------- "What happened to my report?" ----------
// A reporter without an opened record (the login page, a guest who is not registered, no PIN entered) still sees the doctor's
// answer: this browser keeps the secret key of each report for 24 hours, until the login is signed out. A report belongs to the
// login that sent it, so the next guest on a shared device does not see it.
const TRACKED_KEY = 'resortClinicTrackedReports';
const TRACK_MS = 24 * 60 * 60 * 1000;
const myLogin = () => getCurrentUser()?.username || null; // null = sent from the login page

function readTracked() {
  try {
    const list = JSON.parse(localStorage.getItem(TRACKED_KEY));
    return Array.isArray(list) ? list.filter((r) => Date.now() - r.since < TRACK_MS) : [];
  } catch {
    return [];
  }
}

function track(alert, trackingKey = null) {
  try {
    const { photo, description, phone, latitude, longitude, accuracy, address, ...shown } = alert; // only what the reporter sees again
    localStorage.setItem(TRACKED_KEY, JSON.stringify([{ ...shown, trackingKey, login: myLogin(), since: Date.now() }, ...readTracked()]));
  } catch {
    // full storage: the report itself is already sent
  }
}

/** The reports sent from this browser in the last 24 hours, with their newest known status. */
export function getTrackedReports() {
  const all = getEmergencyAlerts();
  const login = myLogin();
  return readTracked().filter((r) => r.login == null || r.login === login).map((r) => (r.trackingKey ? r : all.find((a) => a.id === r.id) || r));
}

/** Backend on: asks for the status of these reports. Returns true when something could be updated. */
export async function syncTrackedReports() {
  const list = readTracked().filter((r) => r.trackingKey && !['Completed', DECLINED].includes(r.status));
  if (!isBackendEnabled() || !list.length) return false;
  const news = new Map();
  await Promise.all(list.map(async (r) => {
    try {
      news.set(r.id, alertFromApi(await apiFetch(`/api/emergencies/public/${encodeURIComponent(r.trackingKey)}`, { auth: false })));
    } catch {
      // asked again in a few seconds
    }
  }));
  if (!news.size) return false;
  localStorage.setItem(TRACKED_KEY, JSON.stringify(readTracked().map((r) => (news.has(r.id)
    ? { ...r, status: news.get(r.id).status, doctorAdvice: news.get(r.id).doctorAdvice, history: news.get(r.id).history } : r))));
  notifyDataChanged();
  return true;
}

export function addEmergencyAlert({ type, location, description = '', phone = '', photo = '', reportedBy, reporterRole, reporterPatientId = null, ...where }) {
  const problem = checkReport({ type, location, photo });
  if (problem) return { ok: false, message: problem };

  const now = new Date();
  const fromPatient = reporterRole === 'patient' || reporterRole === 'guest';
  const status = 'Sent'; // always straight to the doctor
  const alert = {
    id: Date.now(),
    type: type.trim(),
    location: location.trim(),
    description: description.trim(),
    phone: phone.trim(),
    photo: photo || '',
    sentBy: reportedBy || 'Guest',
    reporterRole: reporterRole || 'guest',
    reporterPatientId,
    ...positionOf(where),
    reportedByPatient: fromPatient,
    date: localISO(now),
    time: now.toTimeString().slice(0, 5),
    status,
    doctorAdvice: '',
    history: [{ status, at: now.toISOString(), by: reportedBy || 'Guest' }],
  };
  try {
    saveEmergencyAlerts([alert, ...getEmergencyAlerts()]);
  } catch {
    // the browser storage is full (photos are big)
    return { ok: false, message: 'The photo is too large to save. Please take a smaller photo.' };
  }
  if (fromPatient) track(alert);
  return { ok: true, alert };
}

const MAX_PHOTO_SIDE = 1024;          // pixels: enough to see the incident, small enough to store
const MAX_UNRESIZED_BYTES = 700 * 1024;

const readAsDataUrl = (file) => new Promise((resolve, reject) => {
  const reader = new FileReader();
  reader.onload = () => resolve(reader.result);
  reader.onerror = () => reject(new Error('The photo could not be read.'));
  reader.readAsDataURL(file);
});

/**
 * Turns the photo the patient took (or chose) into a small JPEG data URL (at most 1024 px wide or high).
 * Returns { ok: true, photo } or { ok: false, message }.
 */
export async function readIncidentPhoto(file) {
  if (!file || !String(file.type).startsWith('image/')) {
    return { ok: false, message: 'Please choose a photo (an image file).' };
  }
  try {
    if (typeof window.createImageBitmap === 'function') {
      const image = await window.createImageBitmap(file);
      const scale = Math.min(1, MAX_PHOTO_SIDE / Math.max(image.width, image.height));
      const canvas = document.createElement('canvas');
      canvas.width = Math.round(image.width * scale);
      canvas.height = Math.round(image.height * scale);
      canvas.getContext('2d').drawImage(image, 0, 0, canvas.width, canvas.height);
      return { ok: true, photo: canvas.toDataURL('image/jpeg', 0.75) };
    }
    // Old browsers without createImageBitmap: keep the file as it is if it is small enough
    if (file.size > MAX_UNRESIZED_BYTES) return { ok: false, message: 'The photo is too large. Please take a smaller photo.' };
    return { ok: true, photo: await readAsDataUrl(file) };
  } catch {
    return { ok: false, message: 'The photo could not be read. Please try another one.' };
  }
}

// ---------- Database (only when the backend is on) ----------
const STATUS_FROM_API = {
  PENDING_REVIEW: 'Sent', DECLINED, SENT: 'Sent', ACKNOWLEDGED: 'Acknowledged', ON_THE_WAY: 'On the Way', COMPLETED: 'Completed',
};

/** AlertDto from the API -> the shape the pages use; the history is built from the saved times. */
export const alertFromApi = (d) => {
  const status = STATUS_FROM_API[d.status] || d.status;
  const sentBy = d.reportedBy || 'Guest';
  const history = [{ status: 'Sent', at: d.createdAt, by: sentBy }];
  if (status === DECLINED && d.declinedAt) {
    history.push({ status: NOT_AN_EMERGENCY, at: d.declinedAt, by: 'Doctor' });
  }
  [['Acknowledged', d.acknowledgedAt], ['On the Way', d.onTheWayAt], ['Completed', d.completedAt]]
    .filter(([, at]) => at).forEach(([step, at]) => history.push({ status: step, at, by: 'Doctor' }));
  return {
    id: d.id, type: d.type, location: d.location, description: d.description || '', phone: d.phone || '', photo: d.photo || '',
    sentBy, reporterRole: String(d.reporterRole || '').toLowerCase(), reporterPatientId: d.reporterPatientId ?? null,
    ...positionOf({ ...d, address: d.address || '' }),
    reportedByPatient: d.reportedByPatient, ...splitDateTime(d.createdAt), status, doctorAdvice: d.doctorAdvice || '', history,
  };
};

function keep(alert) {
  saveEmergencyAlerts([alert, ...getEmergencyAlerts().filter((a) => String(a.id) !== String(alert.id))]);
  notifyDataChanged();
  return alert;
}

/** Loads the reports from the database: staff all of them, a patient only her/his own. */
export async function syncEmergencies(role) {
  if (!isBackendEnabled()) return false;
  const list = await apiFetch(role === 'patient' ? '/api/emergencies/mine' : '/api/emergencies');
  saveEmergencyAlerts(list.map(alertFromApi));
  notifyDataChanged();
  return true;
}

/**
 * New report. Backend on: sent to the database first – if that fails nothing is kept here and the
 * reporter is told to call the clinic (a copy only in this browser would never reach the doctor).
 * Returns a Promise of { ok: true, alert } or { ok: false, message }.
 */
export async function reportEmergency(data) {
  if (!isBackendEnabled()) return addEmergencyAlert(data);
  const problem = checkReport(data);
  if (problem) return { ok: false, message: problem };
  const guest = data.reporterRole === 'guest';
  try {
    const saved = await apiFetch(guest ? '/api/emergencies/public' : '/api/emergencies', {
      method: 'POST',
      body: { type: data.type.trim(), location: data.location.trim(), description: data.description || null, phone: data.phone || null, photo: data.photo || null,
        ...positionOf(data), address: data.address || null, ...(guest ? {} : { guestRef: data.guestRef || null }) },
      auth: !guest,
    });
    const alert = keep(alertFromApi(saved));
    if (saved.trackingKey) track(alert, saved.trackingKey);
    return { ok: true, alert };
  } catch (error) {
    return { ok: false, message: `The report could not be sent (${error.message}). Please call the clinic or go to the reception now.` };
  }
}

/** Doctor: "not an emergency" + what the patient should do – in the database when the backend is on.
 *  Returns a Promise of { ok, alert | message }. */
export async function declineReport(id, { advice = '', doctor } = {}) {
  if (!isBackendEnabled()) return declineEmergency(id, { advice, doctor });
  if (!advice.trim()) return { ok: false, message: 'Write what the patient should do.' };
  try {
    const saved = await apiFetch(`/api/emergencies/${id}/decline`, { method: 'PATCH', body: { advice: advice.trim() } });
    return { ok: true, alert: keep(alertFromApi(saved)) };
  } catch (error) {
    return { ok: false, message: error.message };
  }
}

/** Doctor: next status – in the database when the backend is on. Returns a Promise of { ok, alert | message }. */
export async function advanceReport(id, user) {
  if (!isBackendEnabled()) return { ok: true, alert: advanceEmergencyStatus(id, user) };
  try {
    return { ok: true, alert: keep(alertFromApi(await apiFetch(`/api/emergencies/${id}/advance`, { method: 'PATCH' }))) };
  } catch (error) {
    return { ok: false, message: error.message };
  }
}

function updateAlert(id, change) {
  let updated = null;
  const alerts = getEmergencyAlerts().map((alert) => {
    if (alert.id !== id) return alert;
    updated = change(alert);
    return updated;
  });
  saveEmergencyAlerts(alerts);
  return updated;
}

/**
 * Doctor only (demo mode): answer "not an emergency" before he acknowledged the report.
 * The patient sees the advice in "My reports". Returns { ok, alert } or { ok: false, message }.
 */
export function declineEmergency(id, { advice = '', doctor } = {}) {
  const current = getEmergencyAlerts().find((a) => a.id === id);
  if (!current) return { ok: false, message: 'Report not found.' };
  if (current.status !== 'Sent') return { ok: false, message: 'This report was already answered.' };
  if (!advice.trim()) return { ok: false, message: 'Write what the patient should do.' };
  const by = doctor?.name || 'Doctor';
  const alert = updateAlert(id, (a) => ({
    ...a, status: DECLINED, doctorAdvice: advice.trim(), declinedBy: by,
    history: [...(a.history || []), { status: NOT_AN_EMERGENCY, at: new Date().toISOString(), by }],
  }));
  return { ok: true, alert };
}

/** Doctor only: next status, with time and user. */
export function advanceEmergencyStatus(id, user) {
  const alerts = getEmergencyAlerts().map((alert) => {
    if (alert.id !== id) return alert;
    const index = EMERGENCY_STATUSES.indexOf(alert.status);
    if (index < 0 || index >= EMERGENCY_STATUSES.length - 1) return alert;
    const next = EMERGENCY_STATUSES[index + 1];
    return {
      ...alert,
      status: next,
      history: [...(alert.history || []), { status: next, at: new Date().toISOString(), by: user?.name || 'Doctor' }],
    };
  });
  saveEmergencyAlerts(alerts);
  return alerts.find((a) => a.id === id);
}
