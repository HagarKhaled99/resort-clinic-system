// The clinic's monthly report – ONE component for the doctor's Statistics page and the hotels' dashboard,
// so both show the same figures with the same cards and charts. The numbers come from loadMonthlyStats
// (the database when the backend is on). Texts can be translated (the hotel page passes Arabic).
import React from 'react';
import { BarChart, DayChart, DonutChart, GroupTable, MetricCard } from './StatsCharts';

export const REPORT_TEXT = {
  keyFigures: 'Monthly key figures',
  totalCases: 'Total cases', differentPatients: 'different patients',
  followUps: 'Follow-ups completed', missed: 'missed',
  emergencies: 'Emergencies', reportedThisMonth: 'Reported this month',
  guestsStaff: 'Guests / staff', casesByType: 'Cases by patient type',
  perDay: 'Clinic visits per day', perDayHint: 'Every visit to the clinic this month',
  byClassification: 'Cases by classification', byClassificationHint: 'Number and percentage of all cases',
  byNationality: 'Cases by nationality', share: 'Share of all cases', casesUnit: 'cases',
  placeOfStay: 'Place of stay', patientType: 'Patient type (guest / staff / non-guest)',
  topMedicines: 'Top prescribed medicines', units: 'Units', cases: 'Cases', group: 'Group',
  noVisits: 'No visits in this month.',
  yourGuests: 'Your guests', ofAllVisits: 'of all clinic visits', yourGuestsByClassification: 'Your guests by classification',
  typeNames: {},
};

export default function MonthlyReport({ stats, text }) {
  const t = { ...REPORT_TEXT, ...text };
  const count = (label) => stats.byPatientType.find((g) => g.label === label)?.count || 0;
  const empty = stats.totalCases === 0;
  const typeGroups = stats.byPatientType.map((g) => ({ ...g, label: t.typeNames[g.label] || g.label }));
  const share = stats.totalCases ? Math.round(((stats.ownHotelCases || 0) * 1000) / stats.totalCases) / 10 : 0;

  return null;
}
