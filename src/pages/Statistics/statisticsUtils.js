// Monthly statistics (owner: Marvey). Pure functions: easy to test, same rules as the backend
// (GET /api/statistics/monthly). Everything is calculated from saved data – nothing typed by hand.

/** Percentage = cases in a group ÷ total cases × 100, rounded to one decimal. */
export function percent(part, total) {
  if (!total) return 0;
  return Math.round((part * 1000) / total) / 10;
}
