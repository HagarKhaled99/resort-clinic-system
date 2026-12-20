import { useEffect, useState } from 'react';
import { apiFetch, isBackendEnabled } from '../../utils/api';

/**
 * The person's completed visits (GET /api/patients/me/visit-reports): the diagnosis once the doctor confirmed it, the
 * prescribed medicines, the doctor's instructions and the follow-up. Shown only after the person's PIN (the backend
 * checks it). No follow-up planned → "Book a follow-up" opens the normal booking screen.
 */
export const VISIT_TEXT = {
  en: { title: 'Your visit reports', diagnosis: 'Diagnosis', notFinal: 'The doctor has not confirmed the diagnosis yet.', medicines: 'Medicines', instructions: "Doctor's instructions", followUp: 'Follow-up', book: 'Book a follow-up' },
  ar: { title: 'تقارير زياراتك', diagnosis: 'التشخيص', notFinal: 'لم يؤكد الطبيب التشخيص بعد.', medicines: 'الأدوية', instructions: 'تعليمات الطبيب', followUp: 'المتابعة', book: 'احجز موعد متابعة' },
  de: { title: 'Ihre Besuchsberichte', diagnosis: 'Diagnose', notFinal: 'Der Arzt hat die Diagnose noch nicht bestätigt.', medicines: 'Medikamente', instructions: 'Anweisungen des Arztes', followUp: 'Nachkontrolle', book: 'Nachkontrolle buchen' },
  it: { title: 'I tuoi referti di visita', diagnosis: 'Diagnosi', notFinal: 'Il medico non ha ancora confermato la diagnosi.', medicines: 'Farmaci', instructions: 'Istruzioni del medico', followUp: 'Controllo', book: 'Prenota un controllo' },
  ru: { title: 'Отчёты о визитах', diagnosis: 'Диагноз', notFinal: 'Врач ещё не подтвердил диагноз.', medicines: 'Лекарства', instructions: 'Указания врача', followUp: 'Повторный визит', book: 'Записаться на повторный визит' },
  pl: { title: 'Raporty z wizyt', diagnosis: 'Diagnoza', notFinal: 'Lekarz nie potwierdził jeszcze diagnozy.', medicines: 'Leki', instructions: 'Zalecenia lekarza', followUp: 'Wizyta kontrolna', book: 'Umów wizytę kontrolną' },
};

const medicineLine = (p) => [p.medicationName, p.dose, p.frequency, p.durationDays ? `${p.durationDays} d` : '']
  .filter(Boolean).join(' · ');

function MyVisitReports({ patientId, lang = 'en', locale, onBookFollowUp }) {
  const t = VISIT_TEXT[lang] || VISIT_TEXT.en;
  const [reports, setReports] = useState([]);

  useEffect(() => {
    let alive = true;
    setReports([]);
    if (!isBackendEnabled() || !patientId) return undefined;
    apiFetch('/api/patients/me/visit-reports').then((list) => alive && setReports(list)).catch(() => {});
    return () => { alive = false; };
  }, [patientId]);

  if (reports.length === 0) return null;
  return (
    <section className="portal-list portal-visits" aria-label={t.title}>
      <h3>{t.title}</h3>
      <ul>
        {reports.map((r) => (
          <li key={r.id} className="portal-visit">
            <strong>{new Date(r.visitDateTime).toLocaleDateString(locale)}</strong>
            <p><b>{t.diagnosis}:</b> {r.diagnosisFinal ? r.diagnosis : t.notFinal}</p>
            {r.prescriptions?.length > 0 && (
              <p><b>{t.medicines}:</b> {r.prescriptions.map(medicineLine).join('; ')}</p>
            )}
            {(r.treatment || r.instructions) && (
              <p><b>{t.instructions}:</b> {[r.treatment, r.instructions].filter(Boolean).join('. ')}</p>
            )}
            {r.followUpDate ? (
              <p><b>{t.followUp}:</b> {r.followUpDate} {r.followUpTime || ''}{r.followUpReason ? ` – ${r.followUpReason}` : ''}</p>
            ) : onBookFollowUp && (
              <button type="button" className="btn btn-outline btn-sm" onClick={onBookFollowUp}>{t.book}</button>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}

export default MyVisitReports;
