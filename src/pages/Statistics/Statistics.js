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

/**
 * Bar chart drawn as SVG: SVG shapes are printed by every browser,
 * unlike CSS backgrounds (this is why the old graphs disappeared – TA comment 8).
 */
function BarChart({ groups }) {
  const width = 520;
  const barHeight = 26;
  const labelWidth = 150;
  const max = Math.max(1, ...groups.map((g) => g.count));
  const height = Math.max(1, groups.length) * (barHeight + 10);

  return (
    <svg className="chart-svg" viewBox={`0 0 ${width} ${height}`} role="img"
         aria-label="Bar chart of cases per classification">
      {groups.map((g, i) => {
        const y = i * (barHeight + 10);
        const w = ((width - labelWidth - 70) * g.count) / max;
        return (
          <g key={g.label}>
            <text x="0" y={y + barHeight / 1.5} className="chart-label">{g.label}</text>
            <rect x={labelWidth} y={y} width={Math.max(w, 2)} height={barHeight} rx="5" style={{ fill: COLORS[i % COLORS.length] }} />
            <text x={labelWidth + w + 8} y={y + barHeight / 1.5} className="chart-value">
              {g.count} ({g.percent}%)
            </text>
          </g>
        );
      })}
    </svg>
  );
}
