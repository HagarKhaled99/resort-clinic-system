// The clinic's monthly report on the doctor's Statistics page. The numbers come from loadMonthlyStats
// (the database when the backend is on).
import React from 'react';
import { BarChart, DayChart, DonutChart, GroupTable, MetricCard } from './StatsCharts';

const t = {
  keyFigures: 'Monthly key figures',
  totalCases: 'Total cases', differentPatients: 'different patients',
  followUps: 'Follow-ups completed', missed: 'missed',
  emergencies: 'Emergencies', reportedThisMonth: 'Reported this month',
  guestsStaff: 'Guests / staff', casesByType: 'Cases by patient type',
  perDay: 'Clinic visits per day', perDayHint: 'Every visit to the clinic this month',
  byClassification: 'Cases by classification', byClassificationHint: 'Number and percentage of all cases',
  byNationality: 'Cases by nationality', share: 'Share of all cases', casesUnit: 'cases',
  placeOfStay: 'Place of stay', patientType: 'Patient type (guest / staff / non-guest)',
  topMedicines: 'Top prescribed medicines', units: 'Units', cases: 'Cases', group: 'Group',
  noVisits: 'No visits in this month.',
};

export default function MonthlyReport({ stats }) {
  const count = (label) => stats.byPatientType.find((g) => g.label === label)?.count || 0;
  const empty = stats.totalCases === 0;

  return (
    <>
      <section className="metrics-grid" aria-label={t.keyFigures}>
        <MetricCard title={t.totalCases} value={stats.totalCases} caption={`${stats.patientsSeen} ${t.differentPatients}`} tone="blue" />
        <MetricCard title={t.followUps} value={stats.followUpsCompleted} caption={`${stats.followUpsMissed} ${t.missed}`} tone="green" />
        <MetricCard title={t.emergencies} value={stats.emergencies} caption={t.reportedThisMonth} tone="orange" />
        <MetricCard title={t.guestsStaff} value={`${count('Guest')} / ${count('Staff')}`} caption={t.casesByType} tone="purple" />
      </section>

      <article className="panel day-panel">
        <div className="panel-heading"><div><h2>{t.perDay}</h2><p>{t.perDayHint}</p></div></div>
        {empty ? <p className="empty-note">{t.noVisits}</p>
          : <DayChart month={stats.month} days={stats.casesPerDay} label={t.perDay} />}
      </article>

      <section className="analytics-grid">
        <article className="panel">
          <div className="panel-heading"><div><h2>{t.byClassification}</h2><p>{t.byClassificationHint}</p></div></div>
          {empty ? <p className="empty-note">{t.noVisits}</p> : <BarChart groups={stats.byClassification} label={t.byClassification} />}
        </article>
        <article className="panel">
          <div className="panel-heading"><div><h2>{t.byNationality}</h2><p>{t.share}</p></div></div>
          {empty ? <p className="empty-note">{t.noVisits}</p>
            : <DonutChart groups={stats.byNationality} total={stats.totalCases} label="nationality" unit={t.casesUnit} />}
        </article>
      </section>

      <section className="report-grid">
        <GroupTable title={t.placeOfStay} groups={stats.byPlaceOfStay} unit={t.cases} empty={t.noVisits} groupLabel={t.group} />
        <GroupTable title={t.patientType} groups={stats.byPatientType} unit={t.cases} empty={t.noVisits} groupLabel={t.group} />
        <GroupTable title={t.topMedicines} groups={stats.topMedicines} unit={t.units} empty={t.noVisits} groupLabel={t.group} />
      </section>
    </>
  );
}
