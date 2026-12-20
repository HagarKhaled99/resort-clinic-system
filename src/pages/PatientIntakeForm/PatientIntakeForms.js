import { useEffect, useState } from 'react';
import { listIntakeForms } from '../../utils/intakeSelfStore';
import useClinicData from '../../utils/useClinicData';
import IntakeAnswers, { languageInEnglish } from './IntakeAnswers';

/** The patient record: every intake form of this patient, opened to see all answers (newest first). */
function PatientIntakeForms({ patientId }) {
  const dataVersion = useClinicData();
  const [forms, setForms] = useState([]);
  useEffect(() => {
    let current = true;
    listIntakeForms(patientId).then((list) => current && setForms(list));
    return () => { current = false; };
  }, [patientId, dataVersion]);

  if (forms.length === 0) return <p className="pt-empty">No intake form yet.</p>;
  return (
    <ul className="pt-intakes">
      {forms.map((form) => (
        <li key={form.id}>
          <details>
            <summary>
              {String(form.createdAt).slice(0, 10)}
              {' · '}{form.submittedByPatient ? 'filled in by the patient' : 'entered by the clinic'}
              {' · '}{languageInEnglish(form.language)}
              {' '}<span className={`badge ${form.verified ? 'badge-success' : 'badge-warning'}`}>
                {form.verified ? 'Reviewed' : 'Waiting for review'}
              </span>
            </summary>
            {form.notTranslated && <p className="intake-review-warning">Typed answers are not translated – ask the patient or use Sila.</p>}
            <IntakeAnswers answers={form.answers} language={form.language} />
          </details>
        </li>
      ))}
    </ul>
  );
}

export default PatientIntakeForms;
