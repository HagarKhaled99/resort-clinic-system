// =============================================================
//  encounterStore – every saved encounter (owner: Menna).
//  Used by: Encounter page (save), Patients (visit history), Dashboard
//  (today's visits) and Statistics (monthly numbers).
//  With the backend on: syncEncounters() loads /api/encounters; submitEncounter() saves a visit with
//  its prescriptions (stock) and follow-up in ONE database transaction.
// =============================================================
import { visits as seedVisits } from '../data/mockData';
import { apiFetch, isBackendEnabled, notifyDataChanged, splitDateTime } from './api';
import { localISO } from './dates';

const KEY = 'resortClinicEncounters';

const byNewest = (a, b) => `${b.date} ${b.time}`.localeCompare(`${a.date} ${a.time}`);

function load() {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY));
    if (Array.isArray(saved)) return saved;
  } catch {
    // fall back to the demo data
  }
  return seedVisits.map((v) => ({ prescriptions: [], ...v }));
}

function save(list) {
  localStorage.setItem(KEY, JSON.stringify(list));
}

export function getEncounters() {
  return load().sort(byNewest);
}

export function getEncountersForPatient(patientId) {
  return getEncounters().filter((e) => String(e.patientId) === String(patientId));
}

export function getEncountersOnDate(date) {
  return getEncounters().filter((e) => e.date === date);
}

/** month = "2026-11" */
export function getEncountersInMonth(month) {
  return getEncounters().filter((e) => (e.date || '').startsWith(month));
}

/** Saves a new encounter and returns it with its id, date and time. */
export function addEncounter(encounter) {
  const list = load();
  const now = new Date();
  const created = {
    status: 'Completed',
    prescriptions: [],
    date: localISO(now),
    time: now.toTimeString().slice(0, 5),
    ...encounter,
    id: Math.max(0, ...list.map((e) => Number(e.id) || 0)) + 1,
  };
  save([created, ...list]);
  return created;
}

export function updateEncounter(id, changes) {
  const list = load();
  const index = list.findIndex((e) => String(e.id) === String(id));
  if (index < 0) return null;
  list[index] = { ...list[index], ...changes, id: list[index].id };
  save(list);
  return list[index];
}

// ---------- Database (only when the backend is on) ----------
const STATUS_FROM_API = { PROVISIONAL: 'Provisional', CONFIRMED: 'Confirmed' };
// vital sign names: page <-> API
const VITALS = [['systolic', 'systolic'], ['diastolic', 'diastolic'], ['pulse', 'pulse'], ['temperature', 'temperature'],
  ['respiratoryRate', 'respiratoryRate'], ['oxygenSaturation', 'spo2'], ['weight', 'weight']];
// "Investigations" and "Management" have no own column: they are kept in the notes, one line each
const NOTE_LINES = [['investigation', 'Investigations: '], ['disposition', 'Management: ']];

const numberOrNull = (v) => (v === '' || v === undefined || v === null ? null : Number(v));

export const encounterFromApi = (d) => {
  const news2 = d.vitalSigns ? {
    ...(d.vitalSigns.consciousness ? { consciousness: d.vitalSigns.consciousness } : {}),
    ...(d.vitalSigns.onOxygen == null ? {} : { oxygen: d.vitalSigns.onOxygen ? 'oxygen' : 'air' }),
    ...(d.vitalSigns.spo2Scale ? { spo2Scale: String(d.vitalSigns.spo2Scale) } : {}),
  } : {};
  const measured = Object.fromEntries(VITALS.filter(([, api]) => d.vitalSigns?.[api] != null).map(([page, api]) => [page, String(d.vitalSigns[api])]));
  const vitals = { ...measured, ...news2 };
  const requested = (d.investigations || []).map((i) => i.label).join(', ');
  const notes = String(d.notes || '').split('\n');
  const fromNotes = Object.fromEntries(NOTE_LINES.map(([key, prefix]) => [key, (notes.find((l) => l.startsWith(prefix)) || '').slice(prefix.length)]));
  return {
    id: d.id, patientId: d.patientId, ...splitDateTime(d.visitDateTime), status: 'Completed',
    complaint: d.complaint, history: d.history || '', examination: d.examination || '', vitals,
    classification: d.classification, diagnosis: d.diagnosis, diagnosisStatus: STATUS_FROM_API[d.diagnosisStatus] || d.diagnosisStatus,
    treatment: d.treatment || '', instructions: d.instructions || '', ...fromNotes,
    ...(requested ? { investigation: requested } : {}),
    ...(d.mainComplaints ? { mainComplaints: d.mainComplaints, diagnoses: d.diagnoses, suspectedDiagnoses: d.suspectedDiagnoses,
      treatments: d.treatments, furtherInstructions: d.furtherInstructions, investigations: d.investigations } : {}),
    revision: d.revision, updatedAt: d.updatedAt || null, pregnancyStatus: d.pregnancyStatus || '', gestationWeeks: d.gestationWeeks ?? '',
    prescriptions: (d.prescriptions || []).map((p) => ({
      id: p.id, medicationId: p.medicationId ?? '', name: p.medicationName, quantity: p.quantity ?? '', dose: p.dose || '',
      frequency: p.frequency || '', durationDays: p.durationDays ?? '', source: p.source || 'CLINIC', dispensed: p.dispensed ?? true,
      activeIngredient: p.activeIngredient || '', strength: p.strength || '', route: p.route || '', instructions: p.instructions || '',
      rxcui: p.rxcui || '',
    })),
    followUpId: d.fromFollowUpId ?? null, plannedFollowUpId: d.plannedFollowUpId ?? null, warnings: d.warnings || [],
  };
};

/** The Encounter page's visit -> CreateRequest of POST /api/encounters. */
// NEWS2 inputs besides the numbers: ACVPU, air or supplemental oxygen, SpO2 scale (empty = not recorded / Scale 1)
const news2Extras = (v = {}) => ({
  consciousness: v.consciousness || null,
  onOxygen: v.oxygen === 'oxygen' ? true : v.oxygen === 'air' ? false : null,
  spo2Scale: v.spo2Scale ? Number(v.spo2Scale) : null,
});

export const encounterToApi = (e, { followUp = null, fromFollowUpId = null, acknowledgedAlerts = [], submissionId = null,
  nurseVitalSignsId = null, suggestionDecisions = [] } = {}) => ({
  patientId: Number(e.patientId), complaint: e.complaint, history: e.history || null, examination: e.examination || null,
  classification: e.classification, diagnosis: e.diagnosis,
  diagnosisStatus: String(e.diagnosisStatus || 'Provisional').toUpperCase(),
  treatment: e.treatment || null, instructions: e.instructions || null,
  ...(e.mainComplaints ? {
    mainComplaints: e.mainComplaints, diagnoses: e.diagnoses || [], suspectedDiagnoses: e.suspectedDiagnoses || [],
    treatments: e.treatments || [], furtherInstructions: e.furtherInstructions || [], investigations: e.investigations || [],
    suggestionDecisions, revision: e.revision ?? null,
  } : {}),
  // the requests have their own list; the old note line stays only for visits that still have it
  notes: NOTE_LINES.filter(([key]) => e[key] && !(key === 'investigation' && e.investigations)).map(([key, prefix]) => prefix + e[key]).join('\n') || null,
  vitalSigns: VITALS.some(([page]) => e.vitals?.[page] !== undefined) || ['consciousness', 'oxygen', 'spo2Scale'].some((k) => e.vitals?.[k])
    ? { ...Object.fromEntries(VITALS.map(([page, api]) => [api, numberOrNull(e.vitals?.[page])])), ...news2Extras(e.vitals) }
    : null,
  pregnancyStatus: e.pregnancyStatus || null,
  gestationWeeks: e.pregnancyStatus === 'PREGNANT' ? numberOrNull(e.gestationWeeks) : null,
  prescriptions: (e.prescriptions || []).map((p) => ({
    ...(p.id ? { id: p.id } : {}),
    medicationId: numberOrNull(p.medicationId), quantity: numberOrNull(p.quantity), dose: p.dose || null,
    frequency: p.frequency || null, durationDays: numberOrNull(p.durationDays),
    ...(p.source ? { name: p.medicationId ? null : p.name, activeIngredient: p.activeIngredient || null, strength: p.strength || null,
      route: p.route || null, instructions: p.instructions || null, dispensed: Boolean(p.dispensed), rxcui: p.rxcui || null } : {}),
  })),
  followUp, fromFollowUpId: fromFollowUpId ? Number(fromFollowUpId) : null,
  acknowledgedAlerts, submissionId, nurseVitalSignsId,
});

// ---------- Vital signs a nurse records before the doctor's visit (objective values only, V34) ----------
/** Form values (same field names as the visit form) -> the nurse's measurement for the API. No SpO2 scale: a clinical choice. */
export const nurseVitalsToApi = (v) => ({
  ...Object.fromEntries(VITALS.map(([page, api]) => [api, numberOrNull(v[page])])),
  onOxygen: news2Extras(v).onOxygen, consciousness: v.consciousness || null,
});

/** A recording from the API -> visit-form values (only the measured fields). */
export const nurseVitalsToForm = (r) => ({
  ...Object.fromEntries(VITALS.filter(([, api]) => r[api] != null).map(([page, api]) => [page, String(r[api])])),
  ...(r.onOxygen == null ? {} : { oxygen: r.onOxygen ? 'oxygen' : 'air' }),
  ...(r.consciousness ? { consciousness: r.consciousness } : {}),
});

/** Nurse only (the backend refuses everybody else). */
export const recordNurseVitals = (patientId, values) =>
  apiFetch(`/api/patients/${patientId}/vital-signs`, { method: 'POST', body: nurseVitalsToApi(values) });

/** The newest recording the doctor has not confirmed in a visit yet, or null. */
export const openNurseVitals = async (patientId) =>
  (await apiFetch(`/api/patients/${patientId}/vital-signs/open`))[0] || null;

/** Loads every saved visit from the database into this copy. */
const RECENT_DAYS = 30; // the schedule (week view), the patient lists and "last visit"; statistics ask the database

export async function syncEncounters() {
  if (!isBackendEnabled()) return false;
  const from = new Date();
  from.setDate(from.getDate() - RECENT_DAYS);
  save((await apiFetch(`/api/encounters?from=${localISO(from)}`)).map(encounterFromApi));
  notifyDataChanged();
  return true;
}

/**
 * Backend on: saves the visit, takes the prescriptions out of stock, plans the follow-up and completes
 * the follow-up it came from – all in one transaction (nothing is saved if the stock is not enough).
 * followUp = { date, time, reason } or null. Returns the saved visit; throws ApiError with the message.
 */
export async function submitEncounter(encounter, links = {}) {
  const saved = encounterFromApi(await apiFetch('/api/encounters', { method: 'POST', body: encounterToApi(encounter, links) }));
  save([saved, ...load().filter((e) => String(e.id) !== String(saved.id))]);
  notifyDataChanged();
  return saved;
}

/** One saved visit from the database (it may be older than the visits loaded into this copy). */
export async function loadEncounter(id) {
  if (!isBackendEnabled()) return load().find((e) => String(e.id) === String(id)) || null;
  return encounterFromApi(await apiFetch(`/api/encounters/${id}`));
}

/** The doctor corrects a saved visit. The server keeps the version before and moves only the stock difference. */
export async function correctEncounter(id, encounter, links = {}) {
  const saved = encounterFromApi(await apiFetch(`/api/encounters/${id}`, { method: 'PUT', body: encounterToApi(encounter, links) }));
  save([saved, ...load().filter((e) => String(e.id) !== String(saved.id))]);
  notifyDataChanged();
  return saved;
}
