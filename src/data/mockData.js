// =============================================================
//  Demo data (no backend yet). It is only the STARTING data of the shared
//  stores in src/utils (patientStore, encounterStore, followUpStore,
//  medicationStore, emergencyStorage). Pages never read this file directly
//  for lists – they always go through a store, so every page sees the same data.
//  Dates are generated relative to today so the data always looks "live".
// =============================================================

import { localISO } from '../utils/dates';

const addDays = (days) => {
  const d = new Date();
  d.setDate(d.getDate() + days);
  return localISO(d); // "YYYY-MM-DD", local day
};

export const todayISO = () => localISO();

// Demo login accounts moved to src/utils/auth.js (DEMO_USERS).

// ---- Case classifications (used by Clinical Encounter + Statistics) ----
export const caseClassifications = [
  'Gastrointestinal',
  'Respiratory',
  'Injury / Trauma',
  'Skin & Allergy',
  'Heat-related',
  'Cardiac',
  'Other',
];

// ---- Patients ----
// Age is NOT stored (TA comment 3): it is calculated from dateOfBirth with ageFromDob (src/utils/age.js).
// No hotel name on the form (TA comment 4): the place of stay is kept here as placeOfStay + room.
export const patients = [
  { id: 1, name: 'Anna Müller', passport: 'C01X00T47', dateOfBirth: '1992-03-14', gender: 'Female', nationality: 'German', language: 'de', patientType: 'Guest', placeOfStay: 'Sunrise Resort', room: '214', phone: '+49 15122334455', allergies: 'Penicillin', chronicDiseases: '', arrivalDate: addDays(-4), departureDate: addDays(3) },
  { id: 2, name: 'Ivan Petrov', passport: '752184396', dateOfBirth: '1974-07-02', gender: 'Male', nationality: 'Russian', language: 'ru', patientType: 'Guest', placeOfStay: 'Coral Bay Hotel', room: '108', phone: '+7 9123456677', allergies: 'None', chronicDiseases: 'High blood pressure', arrivalDate: addDays(-2), departureDate: addDays(1) },
  { id: 3, name: 'Sara Hassan', passport: '29911201234567', dateOfBirth: '1999-11-20', gender: 'Female', nationality: 'Egyptian', language: 'ar', patientType: 'Staff', placeOfStay: 'Staff housing', room: '305', phone: '+20 1001234567', allergies: 'None', chronicDiseases: '', arrivalDate: '', departureDate: '' },
  { id: 4, name: 'James Wilson', passport: '533481962', dateOfBirth: '1965-05-09', gender: 'Male', nationality: 'British', language: 'en', patientType: 'Guest', placeOfStay: 'Sunrise Resort', room: '412', phone: '+44 7700900123', allergies: 'Aspirin', chronicDiseases: 'Heart disease', arrivalDate: addDays(-6), departureDate: addDays(2) },
  { id: 5, name: 'Giulia Rossi', passport: 'YA1234567', dateOfBirth: '2017-06-18', gender: 'Female', nationality: 'Italian', language: 'it', patientType: 'Guest', placeOfStay: 'Coral Bay Hotel', room: '220', phone: '+39 3471112222', allergies: 'Peanuts', chronicDiseases: '', arrivalDate: addDays(-3), departureDate: addDays(4) },
  { id: 6, name: 'Olga Smirnova', passport: '719356284', dateOfBirth: '1981-09-25', gender: 'Female', nationality: 'Russian', language: 'ru', patientType: 'Guest', placeOfStay: 'Desert Rose Hotel', room: '119', phone: '+7 9037654321', allergies: 'None', chronicDiseases: '', arrivalDate: addDays(-5), departureDate: addDays(0) },
];

// ---- Clinic visits (encounters) ----
// Realistic load (doctor's feedback, Dec 2026): one doctor, clinic hours 09–11 and 18–20, about 1–3 visits a day.
export const visits = [
  { id: 1, patientId: 5, date: addDays(0), time: '09:30', complaint: 'Jellyfish sting on the left leg', classification: 'Skin & Allergy', diagnosis: 'Jellyfish sting', status: 'Completed' },
  { id: 2, patientId: 4, date: addDays(0), time: '10:00', complaint: 'Dizziness after three hours in the sun', classification: 'Heat-related', diagnosis: 'Heat exhaustion', status: 'Waiting' },
  { id: 3, patientId: 2, date: addDays(-1), time: '18:30', complaint: 'Sore throat and fever', classification: 'Respiratory', diagnosis: 'Viral pharyngitis', status: 'Completed' },
  { id: 4, patientId: 6, date: addDays(-2), time: '19:00', complaint: 'Vomiting after a seafood dinner', classification: 'Gastrointestinal', diagnosis: 'Food poisoning', status: 'Completed' },
  { id: 5, patientId: 3, date: addDays(-3), time: '09:00', complaint: 'Abdominal pain & diarrhea', classification: 'Gastrointestinal', diagnosis: "Traveller's diarrhoea", status: 'Completed' },
];

// ---- Follow-ups (starting data of followUpStore) ----
export const followUps = [
  { id: 1, patientId: 2, date: addDays(0), time: '18:00', reason: 'Re-check fever & throat' },
  { id: 2, patientId: 6, date: addDays(0), time: '18:30', reason: 'Hydration check before check-out' },
  { id: 3, patientId: 1, date: addDays(1), time: '10:00', reason: 'Ankle swelling review' },
  { id: 4, patientId: 4, date: addDays(1), time: '18:00', reason: 'Blood pressure follow-up' },
];

// ---- Emergency alerts (starting data of emergencyStorage) ----
// Realistic: a few a week at most, none open at the start (open ones are made by the people using the demo).
export const emergencyAlerts = [
  { id: 1, type: 'Allergic reaction', location: 'Coral Bay Hotel – beach restaurant', details: 'Lip swelling after a dessert with nuts', sentBy: 'Nurse Salma Adel', date: addDays(-2), time: '20:40', status: 'Resolved' },
  { id: 2, type: 'Fall / injury', location: 'Sunrise Resort – room 412', details: 'Older guest fell in the bathroom, cut above the eye', sentBy: 'Nurse Rania Mostafa', date: addDays(-6), time: '07:15', status: 'Resolved' },
];

// The medication inventory now lives in src/utils/medicationStore.js (one source for every page).
