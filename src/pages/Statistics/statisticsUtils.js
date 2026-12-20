import { localISO } from '../../utils/dates';
import { HOTELS } from '../../utils/hotel';

// Monthly statistics (owner: Marvey). Pure functions: easy to test, same rules as the backend
// (StatisticsService: GET /api/statistics/monthly for the doctor, GET /api/hotel/statistics for the hotels –
// one calculation, so the clinic and the hotels always see the same numbers). Only used in demo mode;
// with the backend on, the pages load the report from the database (loadMonthlyStats).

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

export const currentMonth = () => localISO().slice(0, 7);
