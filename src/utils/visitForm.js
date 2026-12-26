// The visit form <-> a saved visit. History and examination are kept as one readable text each; visitToForm() reads that
// text back into the fields, and whatever it does not recognise goes to the free-text field – nothing is lost.
import { examinationOptions, OTHER } from '../data/encounterOptions';

export const PAIN_SYMPTOMS = ['Headache', 'Abdominal pain', 'Sore throat', 'Injury', 'Chest pain'];
export const DURATION_OPTIONS = ['Today', '1–3 days', '4–7 days', 'More than a week', 'Custom'];
export const EXAM_SYSTEMS = [
  { key: 'chest', label: 'Chest' }, { key: 'heart', label: 'Heart' }, { key: 'abdomen', label: 'Abdomen' }, { key: 'neurology', label: 'Neurology' },
];
export const VITAL_FIELDS = ['systolic', 'diastolic', 'pulse', 'temperature', 'respiratoryRate', 'oxygenSaturation', 'weight'];
export const NEWS2_FIELDS = ['consciousness', 'oxygen', 'spo2Scale'];

export const buildHistory = (f) => {
  const duration = f.duration === 'Custom' ? f.durationCustom.trim() : f.duration;
  const showPain = f.symptoms.some((s) => PAIN_SYMPTOMS.includes(s));
  return [
    f.onset && `Onset: ${f.onset}`,
    duration && `Duration: ${duration}`,
    showPain && f.painSeverity !== '' && `Pain: ${f.painSeverity}/10`,
    f.historyExtra.trim(),
  ].filter(Boolean).join(' · ');
};

export const examValue = (f, key) => (f[key] === OTHER ? f[`${key}Other`].trim() : f[key]);

export const buildExamination = (f) => {
  const parts = EXAM_SYSTEMS.map(({ key, label }) => (examValue(f, key) ? `${label}: ${examValue(f, key)}` : '')).filter(Boolean);
  if (f.findings.length > 0) parts.push(`Findings: ${f.findings.join(', ')}`);
  if (f.local.trim()) parts.push(`Local: ${f.local.trim()}`);
  return parts.join('; ');
};

const readHistory = (text) => {
  const form = {};
  const rest = [];
  String(text || '').split(' · ').filter(Boolean).forEach((part) => {
    const m = part.match(/^(Onset|Duration|Pain): (.*)$/s);
    if (m?.[1] === 'Onset' && !form.onset) form.onset = m[2];
    else if (m?.[1] === 'Duration' && !form.duration) {
      if (DURATION_OPTIONS.includes(m[2])) form.duration = m[2];
      else Object.assign(form, { duration: 'Custom', durationCustom: m[2] });
    } else if (m?.[1] === 'Pain' && /^\d+\/10$/.test(m[2])) form.painSeverity = m[2].split('/')[0];
    else rest.push(part);
  });
  return { ...form, historyExtra: rest.join(' · ') };
};

const readExamination = (text, known) => {
  const form = {};
  const local = [];
  String(text || '').split('; ').filter(Boolean).forEach((part) => {
    const [, label, value] = part.match(/^([A-Z][a-z]+): (.*)$/s) || [];
    const system = EXAM_SYSTEMS.find((s) => s.label === label);
    if (system && !form[system.key]) {
      const inList = [...examinationOptions[system.key], ...known(system.key)].includes(value);
      Object.assign(form, inList ? { [system.key]: value } : { [system.key]: OTHER, [`${system.key}Other`]: value });
    } else if (label === 'Findings' && !form.findings) form.findings = value.split(', ');
    else local.push(label === 'Local' ? value : part);
  });
  return { ...form, local: local.join('; ') };
};

/** known(systemKey) = the doctor's own stored values for that field. */
export const visitToForm = (visit, empty, known = () => []) => ({
  ...empty,
  symptoms: visit.mainComplaints?.length ? visit.mainComplaints : [visit.complaint].filter(Boolean),
  ...readHistory(visit.history),
  ...Object.fromEntries([...VITAL_FIELDS, ...NEWS2_FIELDS].filter((k) => visit.vitals?.[k]).map((k) => [k, String(visit.vitals[k])])),
  pregnancyStatus: visit.pregnancyStatus || '',
  gestationWeeks: visit.gestationWeeks ? String(visit.gestationWeeks) : '',
  ...readExamination(visit.examination, known),
  classification: visit.classification,
  diagnoses: visit.diagnoses || (visit.diagnosisStatus === 'Confirmed' ? [visit.diagnosis] : []),
  suspected: visit.suspectedDiagnoses || (visit.diagnosisStatus === 'Confirmed' ? [] : [visit.diagnosis].filter(Boolean)),
  // visits saved before investigations had their own list keep the old text as one request
  investigations: visit.investigations?.length ? visit.investigations
    : visit.investigation && visit.investigation !== 'None' ? [{ label: visit.investigation, category: 'OTHER' }] : [],
  disposition: visit.disposition || '',
  treatments: visit.treatments || [visit.treatment].filter(Boolean),
  procedures: visit.furtherInstructions || [visit.instructions].filter(Boolean),
});
