import { buildMonthlyStats } from '../pages/Statistics/statisticsUtils';
import { loadMonthlyStats } from './statisticsStore';
import fakeBackend from './fakeBackend';

const patients = [
  { id: 1, name: 'Anna Müller', nationality: 'German', placeOfStay: 'Sunrise Resort', room: '214', patientType: 'Guest' },
  { id: 2, name: 'Omar Ali', nationality: 'Egyptian', placeOfStay: 'Staff housing', patientType: 'Staff' },
];
const encounters = [
  { patientId: 1, date: '2026-12-03', classification: 'Respiratory', diagnosis: 'secret' },
  { patientId: 1, date: '2026-12-03', classification: 'Heat-related' },
  { patientId: 2, date: '2026-12-10', classification: 'Respiratory' },
  { patientId: 2, date: '2026-11-30', classification: 'Respiratory' },
];

beforeEach(() => { localStorage.clear(); sessionStorage.clear(); });
