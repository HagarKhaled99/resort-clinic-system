// =============================================================
//  Demo data (no backend yet). It is only the STARTING data of the shared
//  stores in src/utils (patientStore, encounterStore, followUpStore,
//  medicationStore, emergencyStorage). Pages never read this file directly
//  for lists – they always go through a store, so every page sees the same data.
//  Dates are generated relative to today so the data always looks "live".
// =============================================================

const addDays = (days) => {
  const d = new Date();
  d.setDate(d.getDate() + days);
  return d.toISOString().slice(0, 10); // "YYYY-MM-DD"
};

export const todayISO = () => new Date().toISOString().slice(0, 10);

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
  { id: 1, name: 'Anna Müller', dateOfBirth: '1992-03-14', gender: 'Female', nationality: 'German', language: 'de', patientType: 'Guest', placeOfStay: 'Sunrise Resort', room: '214', phone: '+49 15122334455', allergies: 'Penicillin', chronicDiseases: '', arrivalDate: addDays(-4), departureDate: addDays(3) },
  { id: 2, name: 'Ivan Petrov', dateOfBirth: '1974-07-02', gender: 'Male', nationality: 'Russian', language: 'ru', patientType: 'Guest', placeOfStay: 'Coral Bay Hotel', room: '108', phone: '+7 9123456677', allergies: 'None', chronicDiseases: 'High blood pressure', arrivalDate: addDays(-2), departureDate: addDays(1) },
  { id: 3, name: 'Sara Hassan', dateOfBirth: '1999-11-20', gender: 'Female', nationality: 'Egyptian', language: 'ar', patientType: 'Staff', placeOfStay: 'Staff housing', room: '305', phone: '+20 1001234567', allergies: 'None', chronicDiseases: '', arrivalDate: '', departureDate: '' },
  { id: 4, name: 'James Wilson', dateOfBirth: '1965-05-09', gender: 'Male', nationality: 'British', language: 'en', patientType: 'Guest', placeOfStay: 'Sunrise Resort', room: '412', phone: '+44 7700900123', allergies: 'Aspirin', chronicDiseases: 'Heart disease', arrivalDate: addDays(-6), departureDate: addDays(2) },
  { id: 5, name: 'Giulia Rossi', dateOfBirth: '2017-06-18', gender: 'Female', nationality: 'Italian', language: 'it', patientType: 'Guest', placeOfStay: 'Coral Bay Hotel', room: '220', phone: '+39 3471112222', allergies: 'Peanuts', chronicDiseases: '', arrivalDate: addDays(-3), departureDate: addDays(4) },
  { id: 6, name: 'Olga Smirnova', dateOfBirth: '1981-09-25', gender: 'Female', nationality: 'Russian', language: 'ru', patientType: 'Guest', placeOfStay: 'Desert Rose Hotel', room: '119', phone: '+7 9037654321', allergies: 'None', chronicDiseases: '', arrivalDate: addDays(-5), departureDate: addDays(0) },
];

// ---- Clinic visits (encounters) ----
export const visits = [
  { id: 1, patientId: 3, date: addDays(0), time: '08:40', complaint: 'Abdominal pain & diarrhea', classification: 'Gastrointestinal', diagnosis: 'Acute gastroenteritis', status: 'Completed' },
  { id: 2, patientId: 5, date: addDays(0), time: '09:25', complaint: 'Jellyfish sting on leg', classification: 'Skin & Allergy', diagnosis: 'Jellyfish sting', status: 'Completed' },
  { id: 3, patientId: 4, date: addDays(0), time: '10:10', complaint: 'Dizziness after sun exposure', classification: 'Heat-related', diagnosis: 'Heat exhaustion', status: 'In progress' },
  { id: 4, patientId: 1, date: addDays(0), time: '11:05', complaint: 'Sprained ankle at the gym', classification: 'Injury / Trauma', diagnosis: 'Ankle sprain', status: 'Waiting' },
  { id: 5, patientId: 2, date: addDays(-1), time: '18:30', complaint: 'Sore throat and fever', classification: 'Respiratory', diagnosis: 'Pharyngitis', status: 'Completed' },
  { id: 6, patientId: 6, date: addDays(-2), time: '14:15', complaint: 'Food poisoning', classification: 'Gastrointestinal', diagnosis: 'Food poisoning', status: 'Completed' },
];

// ---- Follow-ups (starting data of followUpStore) ----
export const followUps = [
  { id: 1, patientId: 2, date: addDays(0), time: '12:00', reason: 'Re-check fever & throat' },
  { id: 2, patientId: 6, date: addDays(0), time: '13:30', reason: 'Hydration check before check-out' },
  { id: 3, patientId: 3, date: addDays(0), time: '16:00', reason: 'Review response to treatment' },
  { id: 4, patientId: 1, date: addDays(1), time: '10:00', reason: 'Ankle swelling review' },
  { id: 5, patientId: 4, date: addDays(1), time: '16:00', reason: 'Blood pressure follow-up' },
];

// ---- Emergency alerts (starting data of emergencyStorage) ----
export const emergencyAlerts = [
  { id: 1, type: 'Near drowning', location: 'Main pool', details: 'Child pulled from water, conscious, coughing', sentBy: 'Nurse Mona Ali', date: addDays(0), time: '10:42', status: 'Active' },
  { id: 2, type: 'Fall / injury', location: 'Room 412', details: 'Elderly guest fell in bathroom', sentBy: 'Nurse Mona Ali', date: addDays(0), time: '07:15', status: 'Resolved' },
  { id: 3, type: 'Allergic reaction', location: 'Beach restaurant', details: 'Lip swelling after seafood', sentBy: 'Nurse Mona Ali', date: addDays(-1), time: '21:05', status: 'Resolved' },
];

// The medication inventory now lives in src/utils/medicationStore.js (one source for every page).

// ---------------------------------------------------------------------------
// LEGACY – still imported by pages that are not moved to the stores yet
// (old Dashboard / Statistics / Encounter). Removed by Menna's clean-up pull request.
// ---------------------------------------------------------------------------
export const medications = [
  { id: 1, name: 'Paracetamol 500mg', form: 'Tablets', quantity: 240, minQuantity: 50, expiryDate: addDays(210) },
  { id: 2, name: 'Ibuprofen 400mg', form: 'Tablets', quantity: 18, minQuantity: 40, expiryDate: addDays(150) },
  { id: 3, name: 'Loperamide 2mg', form: 'Capsules', quantity: 60, minQuantity: 20, expiryDate: addDays(12) },
  { id: 4, name: 'Oral Rehydration Salts', form: 'Sachets', quantity: 8, minQuantity: 30, expiryDate: addDays(95) },
  { id: 5, name: 'Hydrocortisone Cream 1%', form: 'Tubes', quantity: 14, minQuantity: 5, expiryDate: addDays(-6) },
  { id: 6, name: 'Cetirizine 10mg', form: 'Tablets', quantity: 90, minQuantity: 30, expiryDate: addDays(25) },
  { id: 7, name: 'Adrenaline 1mg/ml', form: 'Ampoules', quantity: 6, minQuantity: 4, expiryDate: addDays(300) },
];

// Small helper: find a patient by id (pages now use getPatient from src/utils/patientStore.js)
export const getPatient = (id) => patients.find((p) => p.id === id);
