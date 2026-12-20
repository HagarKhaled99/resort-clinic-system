import { intakeTranslations } from '../../data/intakeTranslations';
import { SECTIONS } from './intakeRules';
import './IntakeAnswers.css';

const EN = intakeTranslations.en;

/** Language names in English, for the doctor ("ru" -> "Russian", not "Русский"). */
const ENGLISH_NAMES = { en: 'English', ar: 'Arabic', de: 'German', it: 'Italian', ru: 'Russian', pl: 'Polish' };
export const languageInEnglish = (code) => ENGLISH_NAMES[code] || code;

/**
 * Every answer of an intake form, in English for the doctor (user feedback, Dec 2026: "I didn't find everything I
 * filled in"). answers = { 1: { answer: 'YES' | 'NO', details, original } } (1-based, as the backend sends it).
 * A text the patient typed in their own language is shown translated, with their own words underneath.
 */
function IntakeAnswers({ answers, language }) {
  const languageName = languageInEnglish(language);
  return (
    <div className="intake-answers">
      {SECTIONS.map((section) => {
        const rows = [];
        for (let i = section.start; i < section.end; i++) {
          const a = answers?.[i + 1];
          if (a?.answer) rows.push({ i, ...a });
        }
        if (rows.length === 0) return null;
        return (
          <div key={section.key} className="intake-answers-section">
            <h5>{EN.sections[section.key]}</h5>
            <ul>
              {rows.map((a) => {
                const yes = String(a.answer).toUpperCase() === 'YES';
                return (
                  <li key={a.i} className={yes ? 'is-yes' : ''}>
                    <span className="intake-answers-q">{a.i + 1}. {EN.questions[a.i]}</span>
                    <span className={`badge ${yes ? 'badge-warning' : 'badge-muted'}`}>{yes ? 'Yes' : 'No'}</span>
                    {a.details && (
                      <span className="intake-answers-details">
                        {a.details}
                        {a.original && a.original !== a.details && (
                          <small>Patient wrote ({languageName}): <span lang={language}>{a.original}</span> · translated by AI – check with the patient</small>
                        )}
                      </span>
                    )}
                  </li>
                );
              })}
            </ul>
          </div>
        );
      })}
    </div>
  );
}

export default IntakeAnswers;
