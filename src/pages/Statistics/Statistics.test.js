import React from 'react';
import { render, screen, fireEvent } from '@testing-library/react';
import Statistics from './Statistics';
import { buildMonthlyStats, percent, reportTitle, currentMonth } from './statisticsUtils';
import { addEncounter } from '../../utils/encounterStore';

beforeEach(() => localStorage.clear());
