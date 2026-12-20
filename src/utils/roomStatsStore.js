// =============================================================
//  Statistics per hotel room (owner: Hagar; feedback Dec 2026). Backend on: GET /api/statistics/rooms (doctor) or
//  GET /api/hotel/statistics/rooms (hotels – a reception gets its own hotel's rooms only). Demo mode: the same rule
//  on the data in this browser – every visit, emergency and appointment counts for the room the guest was in that day.
//  Counts only: a room is often one family, so no names and no diagnoses.
// =============================================================
import { useEffect, useState } from 'react';
import { apiFetch, isBackendEnabled } from './api';
import { getCurrentUser } from './auth';
import useClinicData from './useClinicData';
import { listStays } from './stayStore';
import { getEncounters } from './encounterStore';
import { getFollowUps } from './followUpStore';
import { getEmergencyAlerts } from './emergencyStorage';
import { HOTELS } from './hotel';

const monthEnd = (month) => {
  const [y, m] = month.split('-').map(Number);
  return new Date(y, m, 0).getDate();
};
