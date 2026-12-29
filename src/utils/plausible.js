// =============================================================
//  Limits that catch typing mistakes in the forms (a birth year of 1700, a temperature of 386). They are not
//  clinical thresholds. The server checks the same limits (backend: validation/Plausible.java, EncounterDtos.java);
//  here the person sees the mistake before anything is sent. Every function returns a sentence, or '' when it is fine.
// =============================================================
import { localISO } from './dates';

export const MAX_AGE = 120;
const FIRST_STAY = '2020-01-01';
const DAY = /^\d{4}-\d{2}-\d{2}$/;

/** "2026-12-29" + n years. The 29th of February becomes the 28th, like on the server. */
export function yearsFrom(iso, years) {
  const [y, m, d] = iso.split('-').map(Number);
  const year = y + years;
  const day = Math.min(d, new Date(year, m, 0).getDate());
  return `${String(year).padStart(4, '0')}-${String(m).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

/** A day of the calendar: not 2026-02-30, and not a year with five digits (a date field allows 20266). */
export function isRealDate(iso) {
  if (!DAY.test(iso || '')) return false;
  const [y, m, d] = iso.split('-').map(Number);
  const date = new Date(2000, m - 1, d);
  date.setFullYear(y, m - 1, d); // new Date(26, …) would mean 1926
  return date.getFullYear() === y && date.getMonth() === m - 1 && date.getDate() === d;
}

/** 'date' | 'future' | 'old' | '' – the portal says it in the guest's language. */
export function birthDateProblem(iso, today = localISO()) {
  if (!iso) return '';
  if (!isRealDate(iso)) return 'date';
  if (iso > today) return 'future';
  return yearsFrom(iso, MAX_AGE + 1) <= today ? 'old' : '';
}

const BIRTH_DATE_TEXT = {
  '': '',
  date: 'The date of birth is not a real date.',
  future: 'The date of birth cannot be in the future.',
  old: `Please check the date of birth: nobody is older than ${MAX_AGE} years.`,
};
export const birthDateMessage = (iso, today) => BIRTH_DATE_TEXT[birthDateProblem(iso, today)];

/** The first day somebody of 120 years can be born on: the "min" of a date-of-birth field. */
export const earliestBirthDate = (today = localISO()) => {
  const first = new Date(`${yearsFrom(today, -(MAX_AGE + 1))}T12:00:00`);
  first.setDate(first.getDate() + 1);
  return localISO(first);
};

/** Letters of any alphabet, no digits. */
export const nameMessage = (name) => (/\p{L}/u.test(name || '') && !/\p{Nd}/u.test(name)
  ? '' : 'Please check the name: it is written with letters, without digits.');

/** Arrival and departure; each may be empty. */
export function stayMessage(arrival, departure, born = '', today = localISO()) {
  if (arrival) {
    if (!isRealDate(arrival)) return 'Please check the arrival date.';
    if (born && arrival < born) return 'The arrival date cannot be before the date of birth.';
    if (arrival < FIRST_STAY || arrival > yearsFrom(today, 1)) return 'Please check the arrival date.';
  }
  if (departure) {
    if (!isRealDate(departure)) return 'Please check the departure date.';
    if (arrival && departure < arrival) return 'The departure date cannot be before the arrival date.';
    if (departure < FIRST_STAY || departure > yearsFrom(today, 2)) return 'Please check the departure date.';
    if (arrival && (new Date(`${departure}T12:00:00Z`) - new Date(`${arrival}T12:00:00Z`)) / 86400000 > 365) {
      return 'Please check the dates: a stay is not longer than one year.';
    }
  }
  return '';
}

/** The day of a planned visit: today or later, at most one year ahead. */
export function plannedDayMessage(iso, today = localISO()) {
  if (!isRealDate(iso)) return 'Please choose a real date.';
  if (iso < today) return 'The date is in the past.';
  return iso > yearsFrom(today, 1) ? 'Please check the date: it is more than one year from now.' : '';
}

export const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s.]{2,}$/;
export const emailMessage = (email) => (!String(email || '').trim() || EMAIL.test(String(email).trim())
  ? '' : 'Please check the e-mail address.');

export const MOST_UNITS = 100000;
/** The expiry month of a delivery: "2027-05", not over yet, at most ten years away. */
export function expiryMessage(month, today = localISO()) {
  if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(month || '')) return 'Enter the expiry month.';
  const now = today.slice(0, 7);
  return month < now || month > yearsFrom(today, 10).slice(0, 7)
    ? 'Please check the expiry month: it is already over or more than ten years away.' : '';
}

/** Field of the form -> what it is called, lowest and highest value that can be true, whole number or not. */
const MEASUREMENTS = {
  systolic: ['Upper blood pressure', 50, 260, true],
  diastolic: ['Lower blood pressure', 30, 160, true],
  pulse: ['Pulse', 20, 250, true],
  temperature: ['Temperature', 30, 44, false],
  respiratoryRate: ['Respiratory rate', 5, 60, true],
  oxygenSaturation: ['Oxygen saturation', 50, 100, true],
  weight: ['Weight', 1, 300, false],
};

/** The first measurement that cannot be true; empty fields are fine. */
export function measurementsMessage(form) {
  for (const [field, [label, low, high, whole]] of Object.entries(MEASUREMENTS)) {
    const typed = String(form[field] ?? '').trim();
    if (!typed) continue;
    const value = Number(typed);
    if (!Number.isFinite(value) || value < low || value > high) return `${label} must be between ${low} and ${high}.`;
    if (whole && !Number.isInteger(value)) return `${label} must be a whole number.`;
  }
  if (form.systolic && form.diastolic && Number(form.systolic) <= Number(form.diastolic)) {
    return 'Please check the blood pressure: the upper value must be higher than the lower one.';
  }
  return '';
}
