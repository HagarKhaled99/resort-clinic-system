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
