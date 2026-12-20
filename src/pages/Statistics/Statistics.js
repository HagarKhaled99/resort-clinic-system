import React, { useState } from 'react';
import './Statistics.css';
import { useMonthlyStats } from '../../utils/statisticsStore';
import { currentMonth, reportTitle } from './statisticsUtils';
import MonthlyReport from './MonthlyReport';
import RoomStats from './RoomStats';
import OutbreakSignals from './OutbreakSignals';

/**
 * Monthly statistics and printable report (owner: Marvey). Doctor only.
 * Backend on: the figures come from the database (GET /api/statistics/monthly) – the same report the hotels see
 * on their dashboard. Demo mode: calculated from the data in this browser with the same rules.
 */
export default function Statistics() {
  const [month, setMonth] = useState(currentMonth());
  const stats = useMonthlyStats(month);

  return null;
}
