// =============================================================
//  The clinic's monthly report (doctor only). Hotel accounts have their own occupancy figures: hotelStatsStore.js.
//  Backend on: GET /api/statistics/monthly, calculated in the database (the browser only keeps recent visits, so counting here would
//  miss older ones). Demo mode: calculated from the data in this browser, with the same rules.
// =============================================================
import { useEffect, useState } from 'react';
import { apiFetch, isBackendEnabled } from './api';
import useClinicData from './useClinicData';
import { getEncounters } from './encounterStore';
import { getPatients } from './patientStore';
import { getFollowUps } from './followUpStore';
import { getEmergencyAlerts } from './emergencyStorage';
import { buildMonthlyStats, reportFromApi } from '../pages/Statistics/statisticsUtils';

/** Promise of the report for "2026-12", or null when the database cannot be reached. */
export async function loadMonthlyStats(month) {
  if (!isBackendEnabled()) return demoStats(month);
  try {
    return reportFromApi(await apiFetch(`/api/statistics/monthly?month=${encodeURIComponent(month)}`));
  } catch {
    return null;
  }
}

function demoStats(month) {
  return buildMonthlyStats(month, {
    encounters: getEncounters(), patients: getPatients(), followUps: getFollowUps(), emergencies: getEmergencyAlerts(),
  });
}

/**
 * The report of a month for a page: undefined while it loads, null when the database cannot be reached.
 * Loaded again when the month changes and when new data arrives (every sync), keeping the old figures meanwhile.
 */
export function useMonthlyStats(month) {
  const version = useClinicData();
  const backend = isBackendEnabled();
  const [loaded, setLoaded] = useState({ month: null, stats: undefined });
  useEffect(() => {
    if (!backend) return undefined;
    let live = true;
    loadMonthlyStats(month).then((stats) => live && setLoaded({ month, stats }));
    return () => { live = false; };
  }, [backend, month, version]);
  if (!backend) return demoStats(month);
  return loaded.month === month ? loaded.stats : undefined;
}
