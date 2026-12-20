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
