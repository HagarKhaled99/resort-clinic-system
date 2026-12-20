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

/** Donut chart drawn as SVG circles with stroke-dasharray (circumference = 100). */
function DonutChart({ groups, total, label }) {
  let offset = 25; // start at 12 o'clock
  return (
    <div className="donut-layout">
      <svg className="donut-svg" viewBox="0 0 42 42" role="img" aria-label={`Donut chart of cases by ${label}`}>
        <circle cx="21" cy="21" r="15.915" fill="none" style={{ stroke: 'var(--surface-sunken)' }} strokeWidth="6" />
        {groups.map((g, i) => {
          const share = total ? (g.count / total) * 100 : 0;
          const circle = (
            <circle key={g.label} cx="21" cy="21" r="15.915" fill="none" style={{ stroke: COLORS[i % COLORS.length] }}
                    strokeWidth="6" strokeDasharray={`${share} ${100 - share}`} strokeDashoffset={offset} />
          );
          offset -= share;
          return circle;
        })}
        <text x="21" y="21" className="donut-total">{total}</text>
        <text x="21" y="26" className="donut-caption">cases</text>
      </svg>
      <ul className="donut-legend">
        {groups.map((g, i) => (
          <li key={g.label}>
            <i className="legend-dot" style={{ background: COLORS[i % COLORS.length] }} />
            <span>{g.label}</span>
            <strong>{g.count} · {g.percent}%</strong>
          </li>
        ))}
      </ul>
    </div>
  );
}

function GroupTable({ title, groups, unit = 'Cases' }) {
  return (
    <article className="panel report-table">
      <h2>{title}</h2>
      {groups.length === 0 ? (
        <p className="empty-note">No data for this month.</p>
      ) : (
        <table className="activity-table">
          <thead><tr><th>Group</th><th>{unit}</th><th>%</th></tr></thead>
          <tbody>
            {groups.map((g) => (
              <tr key={g.label}><td>{g.label}</td><td>{g.count}</td><td>{g.percent}%</td></tr>
            ))}
          </tbody>
        </table>
      )}
    </article>
  );
}

/** Monthly statistics and printable report for the hotels (owner: Marvey). Doctor only. */
export default function Statistics() {
  useClinicData(); // backend on: draw again when new data arrives from the database
  const [month, setMonth] = useState(currentMonth());

  const stats = buildMonthlyStats(month, {
    encounters: getEncounters(),
    patients: getPatients(),
    followUps: getFollowUps(),
    emergencies: getEmergencyAlerts(),
  });

  return (
    <main className="statistics-page">
      <header className="statistics-header">
        <div>
          <p className="eyebrow">CLINIC OVERVIEW</p>
          <h1>Monthly Statistics</h1>
          <p className="page-subtitle report-title">{stats.title}</p>
        </div>
        <div className="statistics-controls">
          <label className="period-pill">
            <span>Month</span>
            <input type="month" value={month} max={currentMonth()} onChange={(e) => setMonth(e.target.value || currentMonth())}
                   aria-label="Month" />
          </label>
          <button className="text-button" type="button" onClick={() => window.print()}>Print report</button>
        </div>
      </header>

      <section className="metrics-grid" aria-label="Monthly key figures">
        <MetricCard title="Total cases" value={stats.totalCases} caption={`${stats.patientsSeen} different patients`} tone="blue" />
        <MetricCard title="Follow-ups completed" value={stats.followUpsCompleted} caption={`${stats.followUpsMissed} missed`} tone="green" />
        <MetricCard title="Emergencies" value={stats.emergencies} caption="Reported this month" tone="orange" />
        <MetricCard title="Guests / staff"
                    value={`${stats.byPatientType.find((g) => g.label === 'Guest')?.count || 0} / ${stats.byPatientType.find((g) => g.label === 'Staff')?.count || 0}`}
                    caption="Cases by patient type" tone="purple" />
      </section>

      <section className="analytics-grid">
        <article className="panel">
          <div className="panel-heading">
            <div><h2>Cases by classification</h2><p>Number and percentage of all cases</p></div>
          </div>
          {stats.totalCases === 0 ? <p className="empty-note">No visits in this month.</p> : <BarChart groups={stats.byClassification} />}
        </article>

        <article className="panel">
          <div className="panel-heading">
            <div><h2>Cases by nationality</h2><p>Share of all cases</p></div>
          </div>
          {stats.totalCases === 0 ? <p className="empty-note">No visits in this month.</p>
            : <DonutChart groups={stats.byNationality} total={stats.totalCases} label="nationality" />}
        </article>
      </section>

      <section className="report-grid">
        <GroupTable title="Place of stay / room" groups={stats.byPlaceOfStay} />
        <GroupTable title="Guest vs staff" groups={stats.byPatientType} />
        <GroupTable title="Top prescribed medicines" groups={stats.topMedicines} unit="Units" />
      </section>

      <p className="demo-note">
        Calculated automatically from the saved visits, follow-ups and emergency reports.
        Percentage = cases in a group ÷ total cases × 100, rounded to one decimal.
      </p>
    </main>
  );
}
