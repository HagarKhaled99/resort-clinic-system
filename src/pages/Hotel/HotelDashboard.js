import { useState } from 'react';
import { useHotelStats } from '../../utils/hotelStatsStore';
import { currentMonth, percent } from '../Statistics/statisticsUtils';
import { DayChart, GroupTable, MetricCard } from '../Statistics/StatsCharts';
import MonthlyReport from '../Statistics/MonthlyReport';
import RoomStats from '../Statistics/RoomStats';
import OutbreakSignals from '../Statistics/OutbreakSignals';
import { useMonthlyStats } from '../../utils/statisticsStore';
import '../Statistics/Statistics.css';

/** "2026-12" in the reception's language: "December 2026" / "ديسمبر 2026". */
const monthName = (month, locale) => {
  const [year, m] = month.split('-').map(Number);
  return new Date(year, m - 1, 1).toLocaleDateString(locale, { month: 'long', year: 'numeric' });
};

/**
 * The hotel's dashboard: its own occupancy, and below it the clinic's monthly statistics – the only clinic data the hotel
 * sees (decision of 28 Dec 2026). Counts only: no names, no diagnoses of a person.
 */
export default function HotelDashboard({ t }) {
  const [month, setMonth] = useState(currentMonth());
  const stats = useHotelStats(month);
  const clinic = useMonthlyStats(month);
  const nationalities = (stats?.byNationality || []).map((g) => ({ ...g, percent: percent(g.count, stats.guests) }));

  return (
    <main className="statistics-page hd-dashboard" aria-label={t.dashboardTitle}>
      <header className="statistics-header">
        <div>
          <p className="eyebrow">{t.dashboardEyebrow}</p>
          <h2 className="hd-dash-title">{t.dashboardTitle}</h2>
          <p className="page-subtitle report-title">{monthName(month, t.locale)}</p>
        </div>
        <div className="statistics-controls">
          <label className="period-pill">
            <span>{t.month}</span>
            <input type="month" value={month} max={currentMonth()} aria-label={t.month}
                   onChange={(e) => setMonth(e.target.value || currentMonth())} />
          </label>
          <button className="text-button" type="button" onClick={() => window.print()}>{t.print}</button>
        </div>
      </header>

      {stats === undefined && <p className="empty-note">{t.loading}</p>}
      {stats === null && <p className="form-error" role="alert">{t.noConnection}</p>}
      {stats && (
        <>
          <section className="metrics-grid" aria-label={t.keyFigures}>
            <MetricCard title={t.guests} value={stats.guests} caption={t.guestsHint} tone="blue" />
            <MetricCard title={t.arrivals} value={stats.arrivals} caption={t.thisMonth} tone="green" />
            <MetricCard title={t.departures} value={stats.departures} caption={t.thisMonth} tone="orange" />
            <MetricCard title={t.roomNights} value={stats.roomNights} caption={`${stats.roomsUsed} ${t.roomsUsed}`} tone="purple" />
          </section>
          <article className="panel day-panel">
            <div className="panel-heading"><div><h2>{t.guestsPerDay}</h2></div></div>
            {stats.guests === 0 ? <p className="empty-note">{t.noGuests}</p>
              : <DayChart month={stats.month} days={stats.guestsPerDay} label={t.guestsPerDay} />}
          </article>
          <section className="report-grid">
            <GroupTable title={t.byNationality} groups={nationalities} unit={t.guests} empty={t.noGuests} groupLabel={t.nationality} />
            <article className="panel report-table" aria-label={t.roomsTitle}>
              <h2>{t.roomsTitle}</h2>
              {stats.rooms.length === 0 ? <p className="empty-note">{t.noGuests}</p> : (
                <div className="table-scroll">
                  <table className="activity-table">
                    <thead><tr><th>{t.room}</th><th>{t.hotel}</th><th>{t.guests}</th><th>{t.nights}</th></tr></thead>
                    <tbody>
                      {stats.rooms.map((r) => <tr key={r.room}><td><strong>{r.room}</strong></td><td>{r.hotel}</td><td>{r.guests}</td><td>{r.nights}</td></tr>)}
                    </tbody>
                  </table>
                </div>
              )}
            </article>
          </section>
        </>
      )}
      <section className="hotel-clinic-part" aria-label={t.clinic.title}>
        <h2>{t.clinic.title}</h2>
        <p className="page-subtitle">{t.clinic.intro}</p>
        {clinic === undefined && <p className="empty-note">{t.clinic.loading}</p>}
        {clinic === null && <p className="form-error" role="alert">{t.clinic.failed}</p>}
        {clinic && <MonthlyReport stats={clinic} t={t.clinic.report} followUps={false} />}
        <RoomStats month={month} t={t.clinic.rooms} appointments={false} />
        <OutbreakSignals />
      </section>
      <p className="demo-note">{t.privacyNote}</p>
    </main>
  );
}
