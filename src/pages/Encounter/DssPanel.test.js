import { useState } from 'react';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import DssPanel, { DssResults } from './DssPanel';
import DssConfirmDialog from './DssConfirmDialog';
import { fieldFlags, plainWords, shortText, summarize, unresolved } from './dss';
import { encounterToApi } from '../../utils/encounterStore';
import { uniqueAllergies } from '../../utils/allergyCheck';
import * as api from '../../utils/api';

jest.mock('../../utils/api', () => ({ apiFetch: jest.fn(), isBackendEnabled: jest.fn(() => true) }));

const heat = { ruleCode: 'CDS-P04', ruleVersion: 2, severity: 'HIGH', title: 'Heat illness and anaphylaxis first aid',
  message: 'Possible severe hyperthermia. Cool the patient.', subject: 'temperature', evidenceType: 'E',
  source: 'IFRC 2025', sourceSection: 'p. 446', pendingApproval: true };
const aggregate = { ruleCode: 'CDS-04', ruleVersion: 1, severity: 'CRITICAL', title: 'NEWS2 7 or more',
  message: 'Emergency assessment. Consider transfer.', subject: 'NEWS2 aggregate', score: 8, evidenceType: 'E',
  pendingApproval: false };
const history = { ruleCode: 'CDS-12', ruleVersion: 1, severity: 'INFO', title: 'Relevant history',
  message: 'Relevant history: allergies none known', subject: 'history', evidenceType: 'O', pendingApproval: false };
const news2 = { status: 'INCOMPLETE', total: 8, missing: ['Consciousness'], note: 'SpO2 Scale 1.',
  parts: [{ parameter: 'rr', label: 'Respiration rate', value: '25 /min', score: 3, status: 'SCORED' },
    { parameter: 'consciousness', label: 'Consciousness', value: null, score: null, status: 'MISSING' }] };

function Changing({ temperature }) {
  const [result, setResult] = useState(null);
  return <DssPanel visit={{ patientId: 3, complaint: 'Fever', vitals: { temperature } }} prescriptions={[]}
                   result={result} onResult={setResult} stale={false} />;
}

function Panel({ visit }) {
  const [result, setResult] = useState(null);
  return <DssPanel visit={visit} prescriptions={[]} result={result} onResult={setResult} stale={false} />;
}

const visit = { patientId: 3, complaint: 'Fever', vitals: { temperature: '40.6', respiratoryRate: '25' } };

test('cards are grouped by severity with problem, triggering data and review; an incomplete NEWS2 is labelled partial', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  api.apiFetch.mockResolvedValueOnce({ alerts: [aggregate, heat, history], news2, withheldRules: [], demoMode: true });
  render(<Panel visit={visit} />); // evaluated automatically – no button press

  // in everyday words, the most serious first
  expect(await screen.findByRole('heading', { name: 'The vital signs together show a high risk' }, { timeout: 2000 })).toBeInTheDocument();
  expect([...document.querySelectorAll('.enc-dss-card h4')].map((h) => h.textContent).slice(0, 2))
    .toEqual(['The vital signs together show a high risk', 'Heat illness and anaphylaxis first aid']);
  expect(screen.getAllByText('Good to know').length).toBeGreaterThan(0); // collapsed group
  expect(screen.getByText('Possible severe hyperthermia.')).toBeInTheDocument(); // first sentence only on the card
  expect(screen.getByText('NEWS2 total 8 (partial – some measurements missing)')).toBeInTheDocument(); // triggering data
  expect(screen.getAllByText('Why').length).toBeGreaterThanOrEqual(2);
  // what to do is complete and never inside the closed details; the hospital band and the clinic's own steps are told apart
  const act = screen.getByText(/Emergency: the doctor sees the patient now.*transfer to a hospital \(RCP, hospital: 7 or more\).*clinic's own emergency steps/);
  expect(act.closest('details')).toBeNull();
  expect(screen.getByText('Serious – stop and check')).toBeInTheDocument();
  // missing information is one neutral card, not a warning
  expect(screen.getByText('Missing information')).toBeInTheDocument();
  expect(screen.getByText('NEWS2 measurements: Consciousness')).toBeInTheDocument();
  expect(screen.getByText('at least 8')).toBeInTheDocument();
  expect(screen.getByText(/Partial score 8 – from the measurements entered only/)).toBeInTheDocument();
  // demo rules are told apart from approved ones
  expect(screen.getByText('demo rule')).toBeInTheDocument();
  expect(screen.getByText(/not yet approved by a physician, for made-up/)).toBeInTheDocument();
  expect(screen.getAllByText('Approved by a physician', { selector: 'dd' }).length).toBeGreaterThan(0);
});

test('collapsing keeps the DSS running and the critical count visible; Recheck evaluates again', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  api.apiFetch.mockResolvedValue({ alerts: [aggregate, heat], news2, withheldRules: [], demoMode: true });
  render(<Panel visit={visit} />);
  expect(await screen.findByText('1 serious', {}, { timeout: 2000 })).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Safety check' }));
  expect(screen.getByRole('button', { name: 'Safety check' })).toHaveAttribute('aria-expanded', 'false');
  expect(screen.getByText('1 serious')).toBeVisible();
  expect(screen.getByText('NEWS2 ≥ 8 (partial)')).toBeVisible();
  expect(screen.getByText('1 missing')).toBeVisible();
  fireEvent.click(screen.getByRole('button', { name: 'Safety check' }));
  fireEvent.click(screen.getByRole('button', { name: 'Check again' }));
  await waitFor(() => expect(api.apiFetch).toHaveBeenCalledTimes(2));
});

test('an older answer that arrives late does not overwrite the newer one', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  const answers = [];
  api.apiFetch.mockImplementation(() => new Promise((resolve) => answers.push(resolve)));
  const { rerender } = render(<Changing temperature="40.6" />);
  await waitFor(() => expect(answers).toHaveLength(1), { timeout: 2000 });
  rerender(<Changing temperature="37.0" />);
  await waitFor(() => expect(answers).toHaveLength(2), { timeout: 2000 });
  await act(async () => answers[1]({ alerts: [], news2, withheldRules: [], demoMode: true }));   // newer first
  await act(async () => answers[0]({ alerts: [heat], news2, withheldRules: [], demoMode: true })); // old, late
  expect(screen.getByText('No clinical warnings')).toBeInTheDocument();
  expect(screen.queryByText('Heat illness and anaphylaxis first aid')).not.toBeInTheDocument();
});

test('real database: pending rules are counted as not applied', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  api.apiFetch.mockResolvedValueOnce({
    alerts: [], news2: { status: 'WITHHELD', total: null, note: 'NEWS2 rule pending physician approval – not shown.' },
    withheldRules: ['CDS-01', 'CDS-P04'], demoMode: false,
  });
  render(<Panel visit={visit} />);
  expect(await screen.findByText('2 rule(s) pending physician approval were not applied.', {}, { timeout: 2000 })).toBeInTheDocument();
  expect(api.apiFetch).toHaveBeenCalledWith('/api/dss/clinical', expect.objectContaining({ method: 'POST' }));
  // never a bare "no warnings" while rules (e.g. the allergy rules) are not applied yet
  expect(screen.getByText('2 rule(s) not applied – pending approval')).toBeInTheDocument();
  expect(screen.queryByText('No clinical warnings')).not.toBeInTheDocument();
  expect(screen.getByText(/No clinical warnings from the approved rules/)).toBeInTheDocument();
});

test('the current form is sent: consciousness, oxygen, scale, pregnancy; missing values stay empty', () => {
  const body = encounterToApi({
    patientId: '3', complaint: 'Fever', diagnosis: 'x', classification: 'Other', pregnancyStatus: 'PREGNANT', gestationWeeks: '20',
    vitals: { pulse: '120', consciousness: 'V', oxygen: 'oxygen', spo2Scale: '2' },
  }, { acknowledgedAlerts: [{ ruleCode: 'CDS-04', subject: null, reason: 'Transfer arranged' }] });
  expect(body.vitalSigns).toEqual(expect.objectContaining({ pulse: 120, respiratoryRate: null, temperature: null,
    consciousness: 'V', onOxygen: true, spo2Scale: 2 }));
  expect(body.pregnancyStatus).toBe('PREGNANT');
  expect(body.gestationWeeks).toBe(20);
  expect(body.acknowledgedAlerts).toHaveLength(1);

  const nothing = encounterToApi({ patientId: '3', complaint: 'Fever', vitals: {} });
  expect(nothing.vitalSigns).toBeNull();
  expect(nothing.pregnancyStatus).toBeNull();
  const air = encounterToApi({ patientId: '3', complaint: 'x', vitals: { oxygen: 'air' } });
  expect(air.vitalSigns).toEqual(expect.objectContaining({ onOxygen: false, consciousness: null }));
});

test('same rule and subject is one card with every detail; only warnings need acknowledging; fields are flagged', () => {
  const allergy = (entry) => ({ ruleCode: 'MED-01', ruleVersion: 1, severity: 'HIGH', title: 'Allergy',
    message: `Allergy entry "${entry}" names amoxicillin.`, subject: 'Amoxicillin 500mg', pendingApproval: false });
  const repeat = { ...heat, severity: 'INFO', repeatNote: 'Already alerted at 17 Dec 10:00 – no change since.' };
  const result = summarize({
    clinical: { alerts: [aggregate, repeat, history], news2, withheldRules: [], demoMode: false },
    medication: { lines: [{ medicationName: 'Amoxicillin 500mg', alerts: [allergy('penicillin (rash)'), allergy('penicillin')], incomplete: [] }] },
  }, 'k');
  const card = result.alerts.find((a) => a.ruleCode === 'MED-01');
  expect(result.alerts.filter((a) => a.ruleCode === 'MED-01')).toHaveLength(1);
  expect(card.messages).toHaveLength(2);
  expect(unresolved(result).map((a) => a.ruleCode)).toEqual(['CDS-04', 'MED-01']);
  expect(fieldFlags({ ...result, alerts: [...result.alerts, { ...heat }] })).toEqual(
    expect.objectContaining({ consciousness: 'missing', temperature: 'warning' }));
});

test('plain words: a possible match is never called certain, only a serious warning asks for a reason, unknown rules keep their title', () => {
  const a = { ruleCode: 'MED-01', subject: 'Ibuprofen 400mg', severity: 'CRITICAL', match: 'CONFIRMED', title: 'Allergy to an active ingredient' };
  expect(plainWords(a).heading).toBe('The patient is allergic to Ibuprofen 400mg');
  expect(plainWords(a).action).toMatch(/write your reason/);
  expect(plainWords({ ...a, match: 'POSSIBLE' }).heading).toBe('Ibuprofen 400mg may match an allergy in the record');
  expect(plainWords({ ...a, severity: 'HIGH' }).action).not.toMatch(/reason/);
  expect(plainWords({ ...a, ruleCode: 'NEW-01' })).toEqual({ heading: 'Allergy to an active ingredient', action: '' });
});

test('the short reason from a U.S. label says what the label says, not only "the U.S."', () => {
  expect(shortText('Ciprofloxacin 500mg + warfarin: the U.S. label of CIPROFLOXACIN (oral), 2026-12-01, says: "Warfarin: the effect may be stronger." [Drug interactions]'))
    .toBe('Ciprofloxacin 500mg + warfarin: US label: "Warfarin: the effect may be stronger." [Drug interactions]');
  expect(shortText('First sentence. Second sentence.')).toBe('First sentence.');
});

test('allergies are shown once, keeping the clinical detail', () => {
  expect(uniqueAllergies('Penicillin, penicillin (rash); Ibuprofen allergy, ibuprofen')).toBe('penicillin (rash), Ibuprofen allergy');
  expect(uniqueAllergies('Peanuts and tree nuts')).toBe('Peanuts and tree nuts');
});

test('confirmation: review goes back; a critical warning needs a reason before continuing', () => {
  const result = summarize({ clinical: { alerts: [aggregate, heat], news2, withheldRules: [], demoMode: true } }, 'k');
  const onReview = jest.fn();
  const onConfirm = jest.fn();
  render(<DssConfirmDialog result={result} onReview={onReview} onConfirm={onConfirm} />);
  expect(screen.getByRole('dialog', { name: 'Please check before you save' })).toBeInTheDocument();
  expect(screen.getByText('2 warnings', { exact: false })).toBeInTheDocument();

  fireEvent.click(screen.getByRole('button', { name: 'I checked – save the visit' }));
  expect(onConfirm).not.toHaveBeenCalled();
  expect(screen.getByText(/Write why you continue/)).toBeInTheDocument();

  fireEvent.change(screen.getByLabelText(/Why do you continue/), { target: { value: 'Ambulance called' } });
  fireEvent.click(screen.getByRole('button', { name: 'I checked – save the visit' }));
  expect(onConfirm).toHaveBeenCalledWith([
    { ruleCode: 'CDS-04', subject: 'NEWS2 aggregate', reason: 'Ambulance called' },
    { ruleCode: 'CDS-P04', subject: 'temperature', reason: 'Ambulance called' },
  ]);

  fireEvent.click(screen.getByRole('button', { name: 'Go back and change' }));
  expect(onReview).toHaveBeenCalled();
});

const missingOnly = {
  status: 'INCOMPLETE', total: 0, missing: ['Respiration rate', 'SpO₂', 'Consciousness'], note: 'SpO2 Scale 1.',
  parts: [{ parameter: 'pulse', label: 'Pulse', value: '72', score: 0, status: 'SCORED' }] };
const news2Score = { ruleCode: 'CDS-01', ruleVersion: 1, severity: 'INFO', title: 'NEWS2 score', subject: 'NEWS2',
  message: 'NEWS2 0 (INCOMPLETE – missing Respiration rate, SpO₂, Consciousness).', evidenceType: 'E', pendingApproval: false };
const incomplete = { ruleCode: 'CDS-08', ruleVersion: 1, severity: 'WARNING', title: 'Incomplete NEWS2 is still calculated',
  subject: 'NEWS2 incomplete', message: 'NEWS2 incomplete: Respiration rate, SpO₂, Consciousness not recorded.', evidenceType: 'E',
  pendingApproval: false };
const pregnancy = { ruleCode: 'CDS-11', ruleVersion: 1, severity: 'WARNING', title: 'Pregnancy status unknown',
  subject: 'pregnancy', message: 'Ask about pregnancy.', evidenceType: 'O', pendingApproval: false };

test('only missing information: no warning counts, no NEWS2 0, one incomplete-assessment card', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  api.apiFetch.mockResolvedValueOnce({ alerts: [news2Score, incomplete, pregnancy], news2: missingOnly, withheldRules: [],
    demoMode: false });
  render(<Panel visit={visit} />);
  expect(await screen.findByText('2 missing', {}, { timeout: 2000 })).toBeInTheDocument();
  expect(screen.getByText('NEWS2 incomplete')).toBeInTheDocument();       // not "NEWS2 0"
  expect(screen.queryByText(/NEWS2 0/)).not.toBeInTheDocument();
  expect(document.querySelector('.enc-dss-count.is-warning, .enc-dss-count.is-critical')).toBeNull();
  expect(screen.getByText('No clinical warnings')).toBeInTheDocument();
  expect(screen.getAllByText(/Pregnancy status not recorded/)).toHaveLength(1); // said once
  expect(screen.getByText(/the visit can still be saved/)).toBeInTheDocument();
  expect(screen.getByText('Partial score and details')).toBeInTheDocument(); // partial score only when expanded
});

test('confirmation with only missing information: separate list, no reason needed, still acknowledged', () => {
  const result = summarize({ clinical: { alerts: [news2Score, incomplete, pregnancy], news2: missingOnly, withheldRules: [],
    demoMode: false } }, 'k');
  const onConfirm = jest.fn();
  render(<DssConfirmDialog result={result} onReview={jest.fn()} onConfirm={onConfirm} />);
  expect(screen.getByRole('dialog', { name: 'Some information is missing. Save anyway?' })).toBeInTheDocument();
  expect(screen.getByText('Missing information (not a warning)')).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Save anyway' }));
  expect(onConfirm).toHaveBeenCalledWith([
    { ruleCode: 'CDS-08', subject: 'NEWS2 incomplete', reason: null },
    { ruleCode: 'CDS-11', subject: 'pregnancy', reason: null },
  ]);
});

test('a medicine that is only selected (not added) is sent to the medication check', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  const noLabel = { ruleCode: 'MED-12', ruleVersion: 1, severity: 'INFO', title: 'No label for this product',
    subject: 'Amoxicillin 500mg', message: 'No label: Amoxicillin 500mg.', evidenceType: 'O', pendingApproval: true };
  api.apiFetch.mockImplementation(async (url) => (url === '/api/dss/clinical'
    ? { alerts: [], news2: { status: 'NOT_RECORDED', total: null, missing: [], parts: [] }, withheldRules: [], demoMode: true,
      history: { allergyStatus: 'DOCUMENTED', allergies: 'Penicillin (rash)' } }
    : { lines: [{ medicationName: 'Amoxicillin 500mg', alerts: [noLabel],
      incomplete: ['no label for this product (An amoxicillin-only label was not retrieved)'] }], withheldRules: [], demoMode: true }));
  render(<DssPanel visit={visit} prescriptions={[{ medicationId: 3, name: 'Amoxicillin 500mg', selected: true }]}
                   result={null} onResult={() => {}} stale={false} />);
  await waitFor(() => expect(api.apiFetch).toHaveBeenCalledWith('/api/dss/medication', expect.anything()), { timeout: 2000 });
});

test('incomplete medicine check with a documented allergy: said in the panel and before saving', () => {
  const noLabel = { ruleCode: 'MED-12', ruleVersion: 1, severity: 'INFO', title: 'No label for this product',
    subject: 'Amoxicillin 500mg', message: 'No label.', evidenceType: 'O', pendingApproval: true };
  const result = { ...summarize({
    clinical: { alerts: [], news2: { status: 'NOT_RECORDED', total: null, missing: [], parts: [] }, withheldRules: [],
      demoMode: true, history: { allergyStatus: 'DOCUMENTED', allergies: 'Penicillin (rash)' } },
    medication: { lines: [{ medicationName: 'Amoxicillin 500mg', alerts: [noLabel], incomplete: ['no label for this product'] }] },
  }, 'k'), selected: ['Amoxicillin 500mg'] };
  const { unmount } = render(<DssResults result={result} stale={false} />);
  expect(screen.getByText('Missing information')).toBeInTheDocument();
  expect(screen.getByText('Amoxicillin 500mg (selected)')).toBeInTheDocument();
  expect(screen.getByText('Medication safety check incomplete – doctor review required.')).toBeInTheDocument();
  expect(screen.getByText(/Documented allergy: Penicillin \(rash\) – check it yourself/)).toBeInTheDocument();
  expect(screen.queryByText('No clinical warnings.')).not.toBeInTheDocument();
  unmount();
  render(<DssConfirmDialog result={result} onReview={jest.fn()} onConfirm={jest.fn()} />);
  expect(screen.getByRole('dialog', { name: 'Some information is missing. Save anyway?' })).toBeInTheDocument();
  expect(screen.getByText(/check it yourself before prescribing/)).toBeInTheDocument();
});

test('the panel links to the clinical rules and references in a new tab, so the unsaved visit stays open', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  api.apiFetch.mockResolvedValueOnce({ alerts: [], news2: null, withheldRules: [], demoMode: true });
  render(<Panel visit={visit} />);
  const link = screen.getByRole('link', { name: /View Clinical Rules & References/ });
  expect(link).toHaveAttribute('href', '/dss-rules');
  expect(link).toHaveAttribute('target', '_blank');
  await waitFor(() => expect(api.apiFetch).toHaveBeenCalled());
});
