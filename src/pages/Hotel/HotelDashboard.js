import { useState } from 'react';
import { useMonthlyStats } from '../../utils/statisticsStore';
import { currentMonth } from '../Statistics/statisticsUtils';
import MonthlyReport from '../Statistics/MonthlyReport';
import RoomStats from '../Statistics/RoomStats';
import '../Statistics/Statistics.css';

/** "2026-12" in the reception's language: "December 2026" / "ديسمبر 2026". */
const monthName = (month, locale) => {
  const [year, m] = month.split('-').map(Number);
  return new Date(year, m - 1, 1).toLocaleDateString(locale, { month: 'long', year: 'numeric' });
};

/**
 * The hotels' dashboard: the clinic's Monthly Statistics – the SAME report the doctor sees, loaded from the clinic
 * database (GET /api/hotel/statistics, one calculation with GET /api/statistics/monthly). A reception also sees
 * its own guests' share. Counts only: no guest can be recognised.
 */
export default function HotelDashboard({ t }) {
  const [month, setMonth] = useState(currentMonth());
  const stats = useMonthlyStats(month);
  return null;
}
