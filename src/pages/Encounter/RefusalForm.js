import { useEffect, useState } from 'react';
import PrintDialog from '../../components/PrintDialog/PrintDialog';
import { apiFetch, isBackendEnabled } from '../../utils/api';
import { REFUSALS } from '../../data/encounterOptions';

const esc = (s) => String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

const STYLE = `
@page { size: A4; margin: 16mm; }
body { font-family: Arial, 'DejaVu Sans', sans-serif; font-size: 11pt; line-height: 1.5; color: #14283c; margin: 0; }
@media screen { body { max-width: 178mm; margin: 0 auto; padding: 8mm; } }
header { border-bottom: 1.5pt solid #17406b; padding-bottom: 6pt; color: #17406b; font-weight: bold; }
header small { display: block; font-weight: normal; color: #3c4d5e; }
h1 { font-size: 16pt; color: #17406b; margin: 12pt 0 8pt; }
table { width: 100%; border-collapse: collapse; } td { padding: 3pt 8pt 3pt 0; vertical-align: top; }
td small, .field small { display: block; font-size: 8.5pt; color: #5b6b7a; }
.box { border: 0.75pt solid #c9d4df; padding: 7pt 9pt; margin: 8pt 0; }
.write { border-bottom: 0.75pt solid #14283c; height: 20pt; }
li { margin-bottom: 4pt; }
.sign td { width: 50%; padding-top: 24pt; } .sign div { border-top: 0.75pt solid #14283c; padding-top: 3pt; }
@media screen and (max-width: 560px) { body { padding: 4mm; } }
`;

const lines = (n) => '<div class="write"></div>'.repeat(n);

/** The form the patient signs. Only what the doctor already wrote is filled in; everything else is an empty line. */
export function refusalFormHtml({ kind, patient, doctorName, clinic = {}, complaint = '', recommended = [], date }) {
  const what = REFUSALS[kind];
  const cell = (label, value) => `<td><small>${label}</small>${esc(value) || '–'}</td>`;
  return `<!DOCTYPE html><html lang="en"><head><meta charset="UTF-8"><title>Patient refusal form</title><style>${STYLE}</style></head><body>
<header>${esc(clinic.clinicName) || 'Clinic'}<small>${esc([clinic.clinicAddress, clinic.clinicPhone].filter(Boolean).join(' · '))}</small></header>
<h1>Patient refusal form – ${esc(what.title)}</h1>
<table><tr>${cell('Patient', patient.name)}${cell('Date of birth', patient.dateOfBirth)}${cell('Passport / ID', patient.passport)}</tr>
<tr>${cell('Room', patient.room)}${cell('Doctor', doctorName)}${cell('Date', date)}</tr>
<tr><td colspan="3"><small>Main complaint</small>${esc(complaint) || '–'}</td></tr></table>
<div class="box"><b>The doctor recommended this ${esc(what.word)}:</b>
${recommended.length ? `<ul>${recommended.map((r) => `<li>${esc(r)}</li>`).join('')}</ul>` : lines(2)}</div>
<div class="box"><b>Possible risks of refusing, explained by the doctor:</b>${lines(3)}</div>
<ul>
<li>The doctor explained to me why this ${esc(what.word)} is recommended, the possible risks of refusing it and the other options.</li>
<li>I could ask questions and I understood the answers.</li>
<li>I refuse it by my own decision. I can change my mind and come back to the clinic at any time.</li>
</ul>
<div class="field"><small>Reason for refusing (optional)</small>${lines(1)}</div>
<div class="field"><small>Language of the explanation / name of the interpreter, if there was one</small>${lines(1)}</div>
<table class="sign"><tr><td><div>Patient's signature (or parent / guardian, with name)</div></td><td><div>Date and time</div></td></tr>
<tr><td><div>Doctor's signature<br>${esc(doctorName)}</div></td><td><div>Witness (name and signature)</div></td></tr></table>
</body></html>`;
}

export default function RefusalForm({ onClose, ...form }) {
  const [clinic, setClinic] = useState(isBackendEnabled() ? null : {});
  useEffect(() => {
    if (isBackendEnabled()) apiFetch('/api/doctor/profile').then(setClinic).catch(() => setClinic({})); // still printable
  }, []);
  return <PrintDialog title="Patient refusal form" html={clinic && refusalFormHtml({ ...form, clinic })} onClose={onClose} />;
}
