// The clinic's monthly report: the doctor's Statistics page and the hotel's dashboard (t = the reception's language). The numbers come from loadMonthlyStats
// (the database when the backend is on).
import React from 'react';
import { BarChart, DayChart, DonutChart, GroupTable, MetricCard } from './StatsCharts';

const EN = {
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
  noVisits: 'No clinic visits in this month. The charts appear after the first visit.', noMedicines: 'No medicines given in this month.',
};

/** followUps = false: without the follow-ups card (the hotel does not see it, user decision). */
export default function MonthlyReport({ stats, t = EN, followUps = true }) {
  const count = (label) => stats.byPatientType.find((g) => g.label === label)?.count || 0;
  const empty = stats.totalCases === 0;

  return (
    <>
      <section className={`metrics-grid${followUps ? '' : ' three'}`} aria-label={t.keyFigures}>
        <MetricCard title={t.totalCases} value={stats.totalCases} caption={`${stats.patientsSeen} ${t.differentPatients}`} tone="blue" />
        {followUps && <MetricCard title={t.followUps} value={stats.followUpsCompleted} caption={`${stats.followUpsMissed} ${t.missed}`} tone="green" />}
        <MetricCard title={t.emergencies} value={stats.emergencies} caption={t.reportedThisMonth} tone="orange" />
        <MetricCard title={t.guestsStaff} value={`${count('Guest')} / ${count('Staff')}`} caption={t.casesByType} tone="purple" />
      </section>

      {empty ? <p className="panel empty-note report-empty">{t.noVisits}</p> : <VisitCharts stats={stats} t={t} />}
    </>
  );
}

/** Only drawn when there were visits: a month without visits is one sentence, not six empty cards. */
function VisitCharts({ stats, t }) {
  return (
    <>
      <article className="panel day-panel">
        <div className="panel-heading"><div><h2>{t.perDay}</h2><p>{t.perDayHint}</p></div></div>
        <DayChart month={stats.month} days={stats.casesPerDay} label={t.perDay} />
      </article>

      <section className="analytics-grid">
        <article className="panel">
          <div className="panel-heading"><div><h2>{t.byClassification}</h2><p>{t.byClassificationHint}</p></div></div>
          <BarChart groups={stats.byClassification} label={t.byClassification} />
        </article>
        <article className="panel">
          <div className="panel-heading"><div><h2>{t.byNationality}</h2><p>{t.share}</p></div></div>
          <DonutChart groups={stats.byNationality} total={stats.totalCases} label="nationality" unit={t.casesUnit} />
        </article>
      </section>

      <section className="report-grid">
        <GroupTable title={t.placeOfStay} groups={stats.byPlaceOfStay} unit={t.cases} empty={t.noVisits} groupLabel={t.group} />
        <GroupTable title={t.patientType} groups={stats.byPatientType} unit={t.cases} empty={t.noVisits} groupLabel={t.group} />
        <GroupTable title={t.topMedicines} groups={stats.topMedicines} unit={t.units} empty={t.noMedicines} groupLabel={t.group} />
      </section>
    </>
  );
}
