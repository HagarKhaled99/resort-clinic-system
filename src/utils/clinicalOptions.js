// Values the doctor typed under "Other", kept per field so they can be chosen again.
// Backend on: /api/clinical-options (doctor only). Demo mode: this browser, with the same rules.
import { apiFetch, isBackendEnabled, notifyDataChanged } from './api';

const KEY = 'resortClinicOptions';
// text that looks like a person's data is never stored (the backend checks the patients' names as well)
const PERSONAL = /@|\d[\d\s()+./-]{5,}\d|\b\d{1,2}[./-]\d{1,2}[./-]\d{2,4}\b|\b(room|patient|passport|phone|mr|mrs|ms|miss)\b/i;

let stored = null;

const load = () => {
  if (stored) return stored;
  if (isBackendEnabled()) return {};
  try {
    return JSON.parse(localStorage.getItem(KEY)) || {};
  } catch {
    return {};
  }
};

export const cleanLabel = (text) => String(text || '').trim().replace(/\s+/g, ' ');
export const sameLabel = (a, b) => cleanLabel(a).toLowerCase() === cleanLabel(b).toLowerCase();

/** Entries once each (upper/lower case and spaces do not matter), the first spelling is kept. */
export const uniqueLabels = (labels) => labels.map(cleanLabel)
  .filter((l, i, all) => l && all.findIndex((x) => sameLabel(x, l)) === i);

export const storedOptions = (category) => load()[category] || [];

export async function syncOptions() {
  if (!isBackendEnabled()) return;
  stored = (await apiFetch('/api/clinical-options')) || {};
  notifyDataChanged();
}

/** Keeps a value for later. Returns the stored spelling; throws with a readable message when it may not be kept. */
export async function keepOption(category, text) {
  const label = cleanLabel(text);
  const known = storedOptions(category).find((o) => sameLabel(o, label));
  if (known) return known;
  if (label.length < 2 || label.length > 100 || PERSONAL.test(label)) {
    throw new Error('Used for this visit only – general medical wording of up to 100 characters is kept for later.');
  }
  let saved = label;
  if (isBackendEnabled()) saved = (await apiFetch('/api/clinical-options', { method: 'POST', body: { category, label } })).label;
  const all = { ...load(), [category]: uniqueLabels([...storedOptions(category), saved]) };
  if (isBackendEnabled()) stored = all;
  else localStorage.setItem(KEY, JSON.stringify(all));
  notifyDataChanged();
  return saved;
}

/** Takes one of the doctor's own values off the list. Saved visits keep their text. */
export async function removeOption(category, label) {
  if (isBackendEnabled()) {
    await apiFetch(`/api/clinical-options?category=${encodeURIComponent(category)}&label=${encodeURIComponent(label)}`, { method: 'DELETE' });
  }
  const all = { ...load(), [category]: storedOptions(category).filter((o) => !sameLabel(o, label)) };
  if (isBackendEnabled()) stored = all;
  else localStorage.setItem(KEY, JSON.stringify(all));
  notifyDataChanged();
}

/** Tests only: forget what was loaded. */
export const forgetOptions = () => { stored = null; };
