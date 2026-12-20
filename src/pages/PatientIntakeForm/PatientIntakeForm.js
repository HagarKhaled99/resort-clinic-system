import React, { useState } from 'react';
import { intakeTranslations } from '../../data/intakeTranslations';
import { getPatients, getPatient, updatePatient } from '../../utils/patientStore';
import { isBackendEnabled } from '../../utils/api';
import useClinicData from '../../utils/useClinicData';
import { submitIntake } from './intakeApi';
import {
  SECTIONS, DETAIL_QUESTIONS, appliesTo, validateAnswers, recordUpdate, safetyWarnings, suggestedClassification,
} from './intakeRules';
import './PatientIntakeForm.css';

// No hotel name (TA comment 4): the clinic serves several hotels – the place of stay is in the patient record.
const PERSONAL_FIELDS = [
  'fullName', 'dateOfBirth', 'nationality', 'roomNumber', 'telephone', 'homeAddress',
  'arrivalDate', 'departureDate', 'travelCompany', 'tourGuideTelephone',
];

const FORM_NUMBER = 'RC-INT-02';

// Printed form for a chosen patient: the personal part is filled in from the patient record.
const RECORD_VALUE = {
  fullName: (p) => p.name,
  dateOfBirth: (p) => p.dateOfBirth || p.dob,
  nationality: (p) => p.nationality,
  roomNumber: (p) => [p.placeOfStay, p.room].filter(Boolean).join(', '),
  telephone: (p) => p.phone,
  homeAddress: (p) => p.address,
  arrivalDate: (p) => p.arrivalDate,
  departureDate: (p) => p.departureDate,
  travelCompany: (p) => p.travelCompany,
  tourGuideTelephone: (p) => p.guidePhone,
};

/** Opened from Patient Records: /patient-intake?patient=7&mode=print (or mode=entry). */
function linkFromUrl() {
  const params = new URLSearchParams(window.location.search);
  const patient = params.get('patient') ? getPatient(params.get('patient')) : null;
  return { patient, mode: params.get('mode') === 'entry' ? 'entry' : 'print' };
}

const sexOf = (p) => (p?.gender === 'Male' ? 'male' : p?.gender === 'Female' ? 'female' : '');

/**
 * Multilingual patient intake form (owner: Marvey).
 *  - "Print blank form": the paper form the patient fills in and signs, in their language.
 *  - "Enter answers": the nurse types in the ticked answers of the signed paper form.
 *    Every Yes/No is mandatory (TA comment 2); the answers are saved in the patient record.
 */
export default function PatientIntakeForm() {
  const [link] = useState(linkFromUrl);
  const [language, setLanguage] = useState(() => (
    link.patient?.language && intakeTranslations[link.patient.language] ? link.patient.language : 'en'));
  const [mode, setMode] = useState(link.mode); // 'print' | 'entry'
  const [patientId, setPatientId] = useState(link.patient ? String(link.patient.id) : '');
  const [answers, setAnswers] = useState({});
  const [details, setDetails] = useState({});
  const [sex, setSex] = useState(() => sexOf(link.patient));
  const [problems, setProblems] = useState([]);
  const [saved, setSaved] = useState('');
  const [saving, setSaving] = useState(false);
  useClinicData(); // backend on: the patient list arrives from the database

  const t = intakeTranslations[language];
  const isArabic = language === 'ar';
  const entry = mode === 'entry';
  const patient = patientId ? getPatient(patientId) : null;
  const missing = new Set(problems.map((p) => p.index));
  const warnings = entry ? safetyWarnings(answers) : [];
  const suggestion = entry ? suggestedClassification(answers) : '';

  const choosePatient = (id) => {
    setPatientId(id);
    const p = getPatient(id);
    setSex(sexOf(p));
    if (p?.language && intakeTranslations[p.language]) setLanguage(p.language);
    setSaved('');
  };

  const updateAnswer = (index, value) => {
    setAnswers((current) => ({ ...current, [index]: value }));
    setSaved('');
  };

  const handleReset = () => {
    setAnswers({});
    setDetails({});
    setProblems([]);
    setSaved('');
  };

  const handleSave = async () => {
    if (!patient) {
      setProblems([{ index: -1, message: 'Choose the patient first.' }]);
      return;
    }
    const found = validateAnswers(answers, details, sex);
    setProblems(found);
    if (found.length) return;

    let update = recordUpdate(answers, details);
    const signedDate = new Date().toISOString().slice(0, 10);
    if (isBackendEnabled()) {
      // saved in the database; the backend updates the patient record with the same rules
      setSaving(true);
      try {
        const result = await submitIntake(patient.id, { answers, details, sex, language, signedDate });
        update = {
          allergies: result.allergies ?? update.allergies,
          chronicDiseases: result.chronicDiseases ?? update.chronicDiseases,
          currentMedicines: result.currentMedicines ?? update.currentMedicines,
        };
      } catch (error) {
        setSaving(false);
        setProblems([{ index: -1, message: error.message }]);
        return;
      }
      setSaving(false);
    }
    updatePatient(patient.id, { ...update, lastIntake: { language, sex, answers, details, signedDate } });
    setSaved(`Saved in ${patient.name}'s record: allergies "${update.allergies}"${update.chronicDiseases ? `, chronic diseases "${update.chronicDiseases}"` : ''}.`);
  };

  return (
    <main className={`intake-page ${entry ? 'is-entry' : 'is-print'}`} dir={isArabic ? 'rtl' : 'ltr'}>
      <header className="intake-header no-print">
        <div>
          <span className="intake-eyebrow">RESORT CLINIC</span>
          <h1>{t.title}</h1>
          <p>{entry ? 'Enter the ticked answers of the signed paper form.' : t.instruction}</p>
        </div>

        <div className="intake-controls">
          <div className="intake-mode" role="group" aria-label="Form mode">
            <button type="button" className={!entry ? 'active' : ''} aria-pressed={!entry} onClick={() => setMode('print')}>
              Print blank form
            </button>
            <button type="button" className={entry ? 'active' : ''} aria-pressed={entry} onClick={() => setMode('entry')}>
              Enter answers
            </button>
          </div>
          <select className="intake-language" value={language} onChange={(e) => setLanguage(e.target.value)}
                  aria-label="Select language">
            {Object.entries(intakeTranslations).map(([code, item]) => (
              <option value={code} key={code}>{item.languageName}</option>
            ))}
          </select>
        </div>
      </header>

      {/* ---------- Printed header: clinic, form number, language ---------- */}
      <div className="intake-print-header print-only">
        <div>
          <strong>Resort Clinic</strong>
          <span>General medical clinic · {t.title}</span>
        </div>
        <div className="intake-form-number">
          <span>Form {FORM_NUMBER}</span>
          <span>{t.languageName}</span>
        </div>
      </div>
      <p className="intake-instruction print-only">{t.instruction}</p>

      <section className="intake-card no-print">
          <h2>Patient</h2>
          {!entry && (
            <p className="intake-hint">
              Choose the patient to print the form with their details filled in, or leave it empty for a blank form.
            </p>
          )}
          <div className="intake-patient-grid">
            <label className="intake-field">
              <span>Patient (from Patient Records)</span>
              <select value={patientId} onChange={(e) => choosePatient(e.target.value)} aria-label="Patient">
                <option value="">{entry ? 'Choose the patient…' : 'Blank form (no patient)'}</option>
                {getPatients().map((p) => (
                  <option key={p.id} value={p.id}>{p.name} – Room {p.room}</option>
                ))}
              </select>
            </label>
            {entry && (
              <label className="intake-field">
                <span>{t.fields.sex}</span>
                <select value={sex} onChange={(e) => setSex(e.target.value)} aria-label="Sex">
                  <option value="">—</option>
                  <option value="male">{t.fields.male}</option>
                  <option value="female">{t.fields.female}</option>
                </select>
              </label>
            )}
          </div>
          <p className="intake-hint">Not in the list? <a href="/patients?new=1">Add a new patient</a> first.</p>
        </section>

      {!entry && (
        <section className="intake-card">
          <h2>{t.fields.fullName} &amp; {t.fields.nationality}</h2>
          <div className="intake-patient-grid">
            {PERSONAL_FIELDS.map((key) => (
              <div className="intake-field intake-line-field" key={key}>
                <span>{t.fields[key]}</span>
                {patient && RECORD_VALUE[key](patient)
                  ? <div className="intake-line is-filled">{RECORD_VALUE[key](patient)}</div>
                  : <div className="intake-line" />}
              </div>
            ))}
            <div className="intake-field">
              <span>{t.fields.sex}</span>
              <div className="intake-tick-row">
                <span className={`intake-box ${patient && sexOf(patient) === 'male' ? 'is-ticked' : ''}`} aria-hidden="true" /> {t.fields.male}
                <span className={`intake-box ${patient && sexOf(patient) === 'female' ? 'is-ticked' : ''}`} aria-hidden="true" /> {t.fields.female}
              </div>
            </div>
          </div>
        </section>
      )}

      {SECTIONS.map((section) => {
        const visible = t.questions.slice(section.start, section.end)
          .map((question, offset) => ({ question, index: section.start + offset }))
          .filter(({ index }) => !entry || appliesTo(index, sex));
        if (visible.length === 0) return null;

        return (
          <section className="intake-card intake-section" key={section.key}>
            <h2>{t.sections[section.key]}</h2>

            {visible.map(({ question, index }) => {
              const needsDetail = DETAIL_QUESTIONS.includes(index);
              return (
                <div className={`intake-question ${missing.has(index) ? 'missing' : ''}`} key={index}>
                  <div className="intake-question-text">
                    <span className="intake-number">{index + 1}</span>
                    <span>{question}</span>
                  </div>

                  {entry ? (
                    <div className="intake-options" role="radiogroup" aria-label={`Question ${index + 1}`}>
                      <label>
                        <input type="radio" name={`question-${index}`} checked={answers[index] === 'yes'}
                               onChange={() => updateAnswer(index, 'yes')} />
                        {t.yes}
                      </label>
                      <label>
                        <input type="radio" name={`question-${index}`} checked={answers[index] === 'no'}
                               onChange={() => updateAnswer(index, 'no')} />
                        {t.no}
                      </label>
                    </div>
                  ) : (
                    <div className="intake-options intake-tick-row">
                      <span className="intake-box" aria-hidden="true" /> {t.yes}
                      <span className="intake-box" aria-hidden="true" /> {t.no}
                    </div>
                  )}

                  {needsDetail && entry && answers[index] === 'yes' && (
                    <input className="intake-detail" type="text" value={details[index] || ''}
                           onChange={(e) => setDetails((d) => ({ ...d, [index]: e.target.value }))}
                           placeholder={t.fields.specify} aria-label={`Question ${index + 1} - specify`} />
                  )}
                  {needsDetail && !entry && (
                    <div className="intake-specify">
                      <span>{t.fields.specify}</span>
                      <div className="intake-line" />
                    </div>
                  )}
                </div>
              );
            })}
          </section>
        );
      })}

      <section className="intake-card intake-signature">
        <h2>{t.fields.confirmation}</h2>
        <div className="intake-signature-grid">
          <div className="intake-field">
            <span>{t.fields.patientSignature}</span>
            <div className="intake-line tall" />
          </div>
          <div className="intake-field">
            <span>{t.fields.date}</span>
            <div className="intake-line tall" />
          </div>
        </div>
      </section>

      {entry && (warnings.length > 0 || suggestion) && (
        <section className="intake-card intake-warnings no-print" aria-live="polite">
          {warnings.map((w) => <p key={w} className="intake-warning">⚠ {w}</p>)}
          {suggestion && <p className="intake-suggestion">Suggested classification: <strong>{suggestion}</strong></p>}
        </section>
      )}

      {problems.length > 0 && (
        <div className="intake-errors no-print" role="alert">
          <strong>The form cannot be saved yet:</strong>
          <ul>{problems.map((p) => <li key={`${p.index}-${p.message}`}>{p.message}</li>)}</ul>
        </div>
      )}
      {saved && <p className="intake-saved no-print" role="status">{saved}</p>}

      <div className="intake-actions no-print">
        {entry ? (
          <>
            <button type="button" onClick={handleReset} className="intake-secondary">Reset</button>
            <button type="button" onClick={handleSave} className="intake-primary" disabled={saving}>{saving ? 'Saving…' : 'Save to patient record'}</button>
          </>
        ) : (
          <>
            <button type="button" onClick={() => setMode('entry')} className="intake-secondary">
              Fill in on screen instead
            </button>
            <button type="button" onClick={() => window.print()} className="intake-primary">
              {patient ? `Print form for ${patient.name}` : 'Print Form'}
            </button>
          </>
        )}
      </div>

      {/* Printed footer in the page margin of every page (next to "Page 1 / 3"), so it never covers a question */}
      <style>{`@media print { @page { @bottom-left { content: ${JSON.stringify(`Resort Clinic · Form ${FORM_NUMBER} · ${t.languageName}`)}; font-size: 9px; color: #444; } } }`}</style>
    </main>
  );
}
