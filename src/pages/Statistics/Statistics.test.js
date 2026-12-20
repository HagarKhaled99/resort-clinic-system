import React from 'react';
import { render, screen, fireEvent } from '@testing-library/react';
import Statistics from './Statistics';
import { buildMonthlyStats, percent, reportTitle, currentMonth } from './statisticsUtils';
import { addEncounter } from '../../utils/encounterStore';

beforeEach(() => localStorage.clear());

describe('calculations', () => {
  test('percentage is rounded to one decimal', () => {
    expect(percent(1, 3)).toBe(33.3);
    expect(percent(2, 3)).toBe(66.7);
    expect(percent(0, 0)).toBe(0);
  });

  test('report title', () => {
    expect(reportTitle('2026-11')).toBe('November 2026 Clinic Report');
  });
});
