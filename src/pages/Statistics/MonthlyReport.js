// The clinic's monthly report – ONE component for the doctor's Statistics page and the hotels' dashboard,
// so both show the same figures with the same cards and charts. The numbers come from loadMonthlyStats
// (the database when the backend is on). Texts can be translated (the hotel page passes Arabic).
import React from 'react';
import { BarChart, DayChart, DonutChart, GroupTable, MetricCard } from './StatsCharts';
