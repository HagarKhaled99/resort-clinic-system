import React, { useState } from 'react';
import './Statistics.css';
import useClinicData from '../../utils/useClinicData';
import { getEncounters } from '../../utils/encounterStore';
import { getPatients } from '../../utils/patientStore';
import { getFollowUps } from '../../utils/followUpStore';
import { getEmergencyAlerts } from '../../utils/emergencyStorage';
import { buildMonthlyStats, currentMonth } from './statisticsUtils';

// Chart colours from the design system (they follow the Day / Night shift theme)
const COLORS = ['var(--lagoon)', 'var(--palm)', 'var(--sun)', 'var(--orchid)', 'var(--danger)', 'var(--lagoon-ink)', 'var(--ink-muted)', 'var(--sun-ink)'];

function MetricCard({ title, value, caption, tone }) {
  return (
    <article className="metric-card">
      <div className="metric-card-top">
        <span className="metric-label">{title}</span>
        <span className={`stat-dot ${tone}`} aria-hidden="true" />
      </div>
      <div className="metric-value">{value}</div>
      <div className="metric-foot"><span className="metric-caption">{caption}</span></div>
    </article>
  );
}
