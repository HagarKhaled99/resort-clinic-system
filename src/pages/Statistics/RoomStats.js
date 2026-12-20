import { useMemo, useState } from 'react';
import { useRoomStats } from '../../utils/roomStatsStore';

export const ROOM_STATS_TEXT = {
  title: 'Statistics per room',
  hint: 'Every visit, emergency and appointment is counted for the room the guest stayed in that day. Counts only – no names or diagnoses.',
  room: 'Room', hotel: 'Hotel', guests: 'Guests', clinicPatients: 'Used the clinic', visits: 'Visits',
  emergencies: 'Emergencies', appointments: 'Appointments', missed: 'Missed', total: 'All rooms',
  search: 'Find a room', onlyActive: 'Only rooms with clinic activity', patients: 'Patients',
  noneClinic: 'No guest from a hotel room used the clinic this month.',
  none: 'No guests stayed in a room this month.', loading: 'Loading the rooms…', error: 'The room figures could not be loaded.',
};

const usedClinic = (r) => r.clinicPatients + r.visits + r.emergencies + r.appointments > 0;
