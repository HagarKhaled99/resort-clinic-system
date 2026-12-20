// Charts and cards of the statistics pages: the clinic's Statistics page and the hotels' dashboard.
import React from 'react';
import './Statistics.css';

// Chart colours from the design system (they follow the Day / Night shift theme)
export const COLORS = ['var(--lagoon)', 'var(--palm)', 'var(--sun)', 'var(--orchid)', 'var(--danger)', 'var(--lagoon-ink)', 'var(--ink-muted)', 'var(--sun-ink)'];

export function MetricCard({ title, value, caption, tone }) {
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
export function BarChart({ groups, label = 'cases per classification' }) {
  const width = 520;
  const barHeight = 26;
  const labelWidth = 150;
  const max = Math.max(1, ...groups.map((g) => g.count));
  const height = Math.max(1, groups.length) * (barHeight + 10);

  return (
    <svg className="chart-svg bar-svg" viewBox={`0 0 ${width} ${height}`} role="img"
         aria-label={`Bar chart of ${label}`}>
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
export function DonutChart({ groups, total, label, unit = 'cases' }) {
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
        <text x="21" y="26" className="donut-caption">{unit}</text>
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

export function GroupTable({ title, groups, unit = 'Cases', empty = 'No data for this month.', groupLabel = 'Group' }) {
  return (
    <article className="panel report-table">
      <h2>{title}</h2>
      {groups.length === 0 ? (
        <p className="empty-note">{empty}</p>
      ) : (
        <table className="activity-table">
          <thead><tr><th>{groupLabel}</th><th>{unit}</th><th>%</th></tr></thead>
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
