// Monthly statistics (owner: Marvey). Pure functions: easy to test, same rules as the backend
// (GET /api/statistics/monthly). Everything is calculated from saved data – nothing typed by hand.

/** Percentage = cases in a group ÷ total cases × 100, rounded to one decimal. */
export function percent(part, total) {
  if (!total) return 0;
  return Math.round((part * 1000) / total) / 10;
}

/** [{ label, count, percent }] sorted by count (largest first), then label. */
export function groupCount(items, keyOf, total = items.length) {
  const counts = new Map();
  items.forEach((item) => {
    const key = keyOf(item) || 'Unknown';
    counts.set(key, (counts.get(key) || 0) + 1);
  });
  return [...counts.entries()]
    .map(([label, count]) => ({ label, count, percent: percent(count, total) }))
    .sort((a, b) => b.count - a.count || a.label.localeCompare(b.label));
}

/** "2026-11" -> "November 2026 Clinic Report" */
export function reportTitle(month) {
  const [year, m] = month.split('-').map(Number);
  const name = new Date(year, m - 1, 1).toLocaleDateString('en-GB', { month: 'long' });
  return `${name} ${year} Clinic Report`;
}

export const currentMonth = () => new Date().toISOString().slice(0, 7);

/**
 * month: "2026-11"
 * data: { encounters, patients, followUps, emergencies } – straight from the shared stores.
 */
export function buildMonthlyStats(month, { encounters, patients, followUps, emergencies }) {
  const inMonth = (date) => (date || '').startsWith(month);
  const cases = encounters.filter((e) => inMonth(e.date));
  const patientOf = (e) => patients.find((p) => String(p.id) === String(e.patientId)) || {};
  const total = cases.length;

  const prescriptions = cases.flatMap((e) => e.prescriptions || []);
  const unitsByMedicine = new Map();
  prescriptions.forEach((p) => unitsByMedicine.set(p.name, (unitsByMedicine.get(p.name) || 0) + Number(p.quantity)));
  const totalUnits = [...unitsByMedicine.values()].reduce((a, b) => a + b, 0);
  const topMedicines = [...unitsByMedicine.entries()]
    .map(([label, count]) => ({ label, count, percent: percent(count, totalUnits) }))
    .sort((a, b) => b.count - a.count || a.label.localeCompare(b.label))
    .slice(0, 5);

  const monthFollowUps = followUps.filter((f) => inMonth(f.date));

  return {
    month,
    title: reportTitle(month),
    totalCases: total,
    patientsSeen: new Set(cases.map((e) => String(e.patientId))).size,
    byClassification: groupCount(cases, (e) => e.classification, total),
    byNationality: groupCount(cases, (e) => patientOf(e).nationality, total),
    byPlaceOfStay: groupCount(cases, (e) => {
      const p = patientOf(e);
      return p.placeOfStay ? `${p.placeOfStay}${p.room ? ` · room ${p.room}` : ''}` : p.room && `Room ${p.room}`;
    }, total),
    byPatientType: groupCount(cases, (e) => patientOf(e).patientType || 'Guest', total),
    followUpsCompleted: monthFollowUps.filter((f) => f.status === 'Completed').length,
    followUpsMissed: monthFollowUps.filter((f) => f.status === 'Missed').length,
    emergencies: emergencies.filter((a) => inMonth(a.date)).length,
    topMedicines,
  };
}
