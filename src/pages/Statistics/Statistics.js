import React, { useState } from 'react';
import './Statistics.css';
import { useMonthlyStats } from '../../utils/statisticsStore';
import { currentMonth, reportTitle } from './statisticsUtils';
import MonthlyReport from './MonthlyReport';
import RoomStats from './RoomStats';
import OutbreakSignals from './OutbreakSignals';
