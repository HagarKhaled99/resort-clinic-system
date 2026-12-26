// =============================================================
//  The HOTEL's own monthly figures: occupancy, arrivals, departures, nationalities (owner: Menna; Dec 2026).
//  Only hotel data – nothing from the clinic. Backend on: GET /api/hotel/statistics (a reception: its own hotel only).
//  Demo mode: the same rules on the stays in this browser.
// =============================================================
import { useEffect, useState } from 'react';
import { apiFetch, isBackendEnabled } from './api';
import { getCurrentUser } from './auth';
import { localISO } from './dates';
import { HOTELS } from './hotel';
import { allStays } from './stayStore';

const nextDay = (iso) => {
  const [y, m, d] = iso.split('-').map(Number);
  return localISO(new Date(y, m - 1, d + 1));
};

/** { month, hotel, guests, arrivals, departures, roomsUsed, roomNights, byNationality, guestsPerDay, rooms } */
export function buildHotelStats(month, stays, hotel = null) {
  const [y, m] = month.split('-').map(Number);
  const first = `${month}-01`;
  const next = localISO(new Date(y, m, 1));
  const until = (s) => (s.checkedOutAt ? s.checkedOutAt.slice(0, 10) : s.plannedDeparture);
  const mine = stays.filter((s) => (!hotel || s.hotel === hotel) && s.arrivalDate < next && until(s) >= first);
  const nationalities = new Map();
  const perDay = new Map();
  const rooms = new Map();
  mine.forEach((s) => {
    nationalities.set(s.nationality, (nationalities.get(s.nationality) || 0) + 1);
    const room = rooms.get(s.room) || { room: s.room, hotel: s.hotel, guests: 0, days: new Set() };
    room.guests += 1;
    const end = until(s) < next ? until(s) : next;
    for (let day = s.arrivalDate > first ? s.arrivalDate : first; day < end; day = nextDay(day)) {
      perDay.set(day, (perDay.get(day) || 0) + 1);
      room.days.add(day);
    }
    rooms.set(s.room, room);
  });
  const list = [...rooms.values()].map(({ days, ...r }) => ({ ...r, nights: days.size })).sort((a, b) => a.room.localeCompare(b.room));
  return {
    month, hotel, guests: mine.length, arrivals: mine.filter((s) => s.arrivalDate >= first).length,
    departures: mine.filter((s) => until(s) < next).length, roomsUsed: list.length, roomNights: list.reduce((n, r) => n + r.nights, 0),
    byNationality: [...nationalities].map(([label, count]) => ({ label, count })).sort((a, b) => b.count - a.count || a.label.localeCompare(b.label)),
    guestsPerDay: [...perDay].sort(([a], [b]) => a.localeCompare(b)).map(([date, count]) => ({ date, count })), rooms: list,
  };
}

export async function loadHotelStats(month) {
  if (!isBackendEnabled()) return buildHotelStats(month, allStays(), HOTELS[getCurrentUser()?.hotelCode] || null);
  try {
    return await apiFetch(`/api/hotel/statistics?month=${encodeURIComponent(month)}`);
  } catch {
    return null;
  }
}

/** undefined while loading, null when the server cannot be reached, otherwise the report. */
export function useHotelStats(month) {
  const [loaded, setLoaded] = useState({ month: null, stats: undefined });
  useEffect(() => {
    let live = true;
    loadHotelStats(month).then((stats) => live && setLoaded({ month, stats }));
    return () => { live = false; };
  }, [month]);
  return loaded.month === month ? loaded.stats : undefined;
}
