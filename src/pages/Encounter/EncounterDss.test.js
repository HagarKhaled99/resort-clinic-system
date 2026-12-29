import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import Encounter from './Encounter';
import { login } from '../../utils/auth';
import * as api from '../../utils/api';

jest.mock('../../utils/api', () => ({
  ...jest.requireActual('../../utils/api'), apiFetch: jest.fn(), isBackendEnabled: jest.fn(),
}));

// What the backend answers: CDS-11 while pregnancy is not recorded for a woman of child-bearing age
const pregnancyUnknown = { ruleCode: 'CDS-11', ruleVersion: 1, severity: 'WARNING', title: 'Pregnancy status not recorded',
  message: 'Record the pregnancy status. NEWS2 is not validated in pregnancy.', subject: 'pregnancy', evidenceType: 'E',
  pendingApproval: true };
let clinicalRequests;

beforeEach(async () => {
  localStorage.clear();
  sessionStorage.clear();
  api.isBackendEnabled.mockReturnValue(false);
  await login('doctor', '1234', 'doctor');
  api.isBackendEnabled.mockReturnValue(true);
  clinicalRequests = [];
  api.apiFetch.mockImplementation(async (url, options) => {
    if (url === '/api/dss/clinical') {
      clinicalRequests.push(options.body);
      const unknown = !options.body.pregnancyStatus || options.body.pregnancyStatus === 'UNKNOWN';
      return { alerts: unknown ? [pregnancyUnknown] : [], withheldRules: [], demoMode: true,
        news2: { status: 'NOT_RECORDED', total: null, missing: [], parts: [], note: 'No vital signs recorded yet.' } };
    }
    if (url.includes('/intake-forms')) {
      return [{ id: 7, patientId: 1, createdAt: '2026-12-15T10:00:00', answers: { 29: { answer: 'NO' } } }];
    }
    return [];
  });
  jest.useFakeTimers();
});

afterEach(() => {
  jest.useRealTimers();
});

test('pregnancy unknown, then confirmed by the doctor: the warning goes away by itself (no click, no reload)', async () => {
  render(<MemoryRouter initialEntries={['/encounter?patient=1']}><Encounter /></MemoryRouter>);

  // evaluated automatically when the visit opens (after the debounce), nothing clicked
  expect(clinicalRequests).toHaveLength(0);
  await act(async () => { jest.advanceTimersByTime(700); });
  expect(await screen.findByText('Pregnancy status not recorded', { selector: '.enc-dss-missing li' })).toBeInTheDocument();
  expect(screen.getByText('1 missing')).toBeInTheDocument(); // missing information, not a clinical warning
  expect(clinicalRequests[0].pregnancyStatus).toBeNull();
  expect(await screen.findByText(/Intake form \(2026-12-15\)/)).toBeInTheDocument(); // the patient's own answer

  // typing several vital signs quickly = one request (debounced), with the unsaved values
  fireEvent.change(screen.getByLabelText('Pulse (bpm)'), { target: { value: '9' } });
  fireEvent.change(screen.getByLabelText('Pulse (bpm)'), { target: { value: '96' } });
  fireEvent.change(screen.getByLabelText('Temperature (°C)'), { target: { value: '38.2' } });
  await act(async () => { jest.advanceTimersByTime(700); });
  await waitFor(() => expect(clinicalRequests).toHaveLength(2));
  expect(clinicalRequests[1].vitalSigns).toEqual(expect.objectContaining({ pulse: 96, temperature: 38.2, consciousness: null }));

  // the doctor confirms the status: re-evaluated, the warning is removed
  fireEvent.change(screen.getByLabelText(/Pregnancy status/), { target: { value: 'NOT_PREGNANT' } });
  await act(async () => { jest.advanceTimersByTime(700); });
  await waitFor(() => expect(screen.queryByText('Pregnancy status not recorded', { selector: '.enc-dss-missing li' })).not.toBeInTheDocument());
  expect(clinicalRequests[clinicalRequests.length - 1].pregnancyStatus).toBe('NOT_PREGNANT');
  expect(screen.queryByText('1 missing')).not.toBeInTheDocument();
  expect(screen.getByText('No clinical warnings')).toBeInTheDocument();
  expect(screen.getByLabelText('Pulse (bpm)')).toHaveValue(96); // unsaved form kept
});

test('Sila opens beside the visit in the patient\'s language; minimizing and closing keep the unsaved visit', async () => {
  render(<MemoryRouter initialEntries={['/encounter?patient=1']}><Encounter /></MemoryRouter>);
  fireEvent.change(screen.getByLabelText('Pulse (bpm)'), { target: { value: '88' } });

  fireEvent.click(screen.getByRole('button', { name: 'Sila' }));
  const panel = screen.getByRole('complementary', { name: 'Sila interpreter' });
  expect(screen.getByLabelText('Patient language')).toHaveValue('de'); // Anna Müller speaks German

  fireEvent.click(screen.getByRole('button', { name: 'Minimize' }));
  expect(panel).not.toBeVisible();
  expect(screen.getByLabelText('Pulse (bpm)')).toHaveValue(88);
  fireEvent.click(screen.getByRole('button', { name: 'Sila' }));
  expect(screen.getByRole('complementary', { name: 'Sila interpreter' })).toBeVisible();

  fireEvent.click(screen.getByRole('button', { name: 'Close' }));
  expect(screen.queryByRole('complementary', { name: 'Sila interpreter' })).not.toBeInTheDocument();
  expect(screen.getByLabelText('Pulse (bpm)')).toHaveValue(88);
  await act(async () => { jest.advanceTimersByTime(700); });
});

test('choosing a medicine checks it at once – before "Add medicine" – and removing the choice removes the finding', async () => {
  const allergy = { ruleCode: 'MED-02', ruleVersion: 1, severity: 'CRITICAL', title: 'Allergy to a class named in the label',
    message: 'Penicillin allergy: the label names penicillins.', subject: 'Amoxicillin 500mg', evidenceType: 'E', pendingApproval: true };
  const medicationRequests = [];
  const base = api.apiFetch.getMockImplementation();
  api.apiFetch.mockImplementation(async (url, options) => {
    if (url === '/api/dss/medication') {
      medicationRequests.push(options.body);
      return { lines: options.body.medicines.map((m) => ({ key: m.key, medicationName: 'Amoxicillin 500mg', alerts: [allergy], incomplete: [] })), withheldRules: [], demoMode: true };
    }
    return base(url, options);
  });
  render(<MemoryRouter initialEntries={['/encounter?patient=1']}><Encounter /></MemoryRouter>);
  await act(async () => { jest.advanceTimersByTime(700); });
  expect(medicationRequests).toHaveLength(0);

  fireEvent.change(screen.getByLabelText('Medicine'), { target: { value: '3' } }); // Amoxicillin 500mg, not added
  await act(async () => { jest.advanceTimersByTime(700); });
  await waitFor(() => expect(medicationRequests).toHaveLength(1));
  expect(medicationRequests[0].medicines).toEqual([expect.objectContaining({ medicationId: 3 })]);
  // said beside the medicine and in the panel
  expect(await screen.findAllByText("Amoxicillin 500mg fits an allergy in the patient's record")).toHaveLength(2);
  expect(screen.getByText('1 serious')).toBeInTheDocument();
  expect(screen.getByText('Selected (not added yet): Amoxicillin 500mg', { exact: false })).toBeInTheDocument();
  // chosen is not prescribed: the form says so, and saving stops instead of dropping the medicine silently
  expect(screen.getByText(/Not prescribed yet/)).toHaveTextContent('Amoxicillin 500mg');
  fireEvent.click(screen.getByRole('button', { name: /save visit/i }));
  expect(await screen.findByText(/Amoxicillin 500mg is chosen but not added to the prescription/)).toBeInTheDocument();
  expect(api.apiFetch.mock.calls.some(([url, o]) => url === '/api/encounters' && o?.method === 'POST')).toBe(false);

  fireEvent.change(screen.getByLabelText('Medicine'), { target: { value: '' } }); // choice removed
  await act(async () => { jest.advanceTimersByTime(700); });
  await waitFor(() => expect(screen.queryByText('1 serious')).not.toBeInTheDocument());
  expect(screen.queryByText(/fits an allergy/)).not.toBeInTheDocument();
  expect(screen.queryByText(/Not prescribed yet/)).not.toBeInTheDocument();
});

test('backend on: an added medicine is sent with the visit – also after "Save anyway" in the decision-support dialog', async () => {
  const posted = [];
  const base = api.apiFetch.getMockImplementation();
  api.apiFetch.mockImplementation(async (url, options) => {
    if (url === '/api/dss/medication') return { lines: [], withheldRules: [], demoMode: true };
    if (url === '/api/encounters' && options?.method === 'POST') {
      posted.push(options.body);
      return { id: 99, patientId: 2, date: '2026-12-17', complaint: 'Fever', diagnosis: 'x', prescriptions: [] };
    }
    return base(url, options);
  });
  render(<MemoryRouter initialEntries={['/encounter?patient=2']}><Encounter /></MemoryRouter>);
  await act(async () => { jest.advanceTimersByTime(700); });
  fireEvent.click(screen.getByRole('button', { name: 'Fever' }));
  fireEvent.change(document.querySelector('select[name="disposition"]'), { target: { value: 'Treated and discharged' } });
  fireEvent.change(screen.getByLabelText('Classification'), { target: { value: 'Gastrointestinal' } });
  fireEvent.click(screen.getByRole('button', { name: 'Constipation' }));
  const select = screen.getByLabelText('Medicine');
  const option = [...select.options].find((o) => o.textContent.startsWith('Paracetamol'));
  fireEvent.change(select, { target: { value: option.value } });
  fireEvent.change(screen.getByLabelText('Quantity (units)'), { target: { value: '3' } });
  fireEvent.click(screen.getByRole('button', { name: 'Add medicine' }));
  expect(screen.queryByText(/Not prescribed yet/)).not.toBeInTheDocument();

  fireEvent.click(screen.getByRole('button', { name: /save visit/i }));
  await act(async () => { jest.advanceTimersByTime(700); });
  const dialog = await screen.findByRole('dialog');
  fireEvent.click(within(dialog).getAllByRole('button').find((b) => /save/i.test(b.textContent)));
  await waitFor(() => expect(posted).toHaveLength(1));
  expect(posted[0].prescriptions).toEqual([expect.objectContaining({ medicationId: Number(option.value), quantity: 3 })]);
});

test('an older answer of the server never replaces the check of the medicine written now', async () => {
  const waiting = [];
  const base = api.apiFetch.getMockImplementation();
  api.apiFetch.mockImplementation((url, options) => (url === '/api/dss/medication'
    ? new Promise((resolve) => waiting.push({ body: options.body, resolve })) : base(url, options)));
  render(<MemoryRouter initialEntries={['/encounter?patient=2']}><Encounter /></MemoryRouter>);
  fireEvent.click(screen.getByLabelText('Type by hand'));
  const name = screen.getByLabelText('Medicine name');
  const answer = async (request, title) => act(async () => request.resolve({ withheldRules: [], demoMode: true, lines: request.body.medicines.map((m) => ({
    key: m.key, medicationName: m.name, incomplete: [], alerts: [{ ruleCode: 'ALLERGY', severity: 'CRITICAL', title, message: title, subject: m.name }] })) }));

  fireEvent.change(name, { target: { value: 'Old medicine' } });
  await act(async () => { jest.advanceTimersByTime(700); });
  fireEvent.change(name, { target: { value: 'New medicine' } });
  await act(async () => { jest.advanceTimersByTime(700); });
  expect(waiting.map((w) => w.body.medicines[0].name)).toEqual(['Old medicine', 'New medicine']);
  await answer(waiting[1], 'Newer answer');
  expect((await screen.findAllByText(/Newer answer/)).length).toBeGreaterThan(0);
  await answer(waiting[0], 'Older answer');
  expect(screen.queryByText(/Older answer/)).not.toBeInTheDocument();
  expect(screen.getAllByText(/Newer answer/).length).toBeGreaterThan(0);
});

test('a medicine the check cannot identify never gets "No clinical warnings"', async () => {
  const base = api.apiFetch.getMockImplementation();
  api.apiFetch.mockImplementation(async (url, options) => {
    if (url === '/api/dss/clinical') return { alerts: [], withheldRules: [], demoMode: true, news2: null };
    if (url === '/api/dss/medication') {
      return { withheldRules: [], demoMode: true, lines: options.body.medicines.map((m) => ({ key: m.key, medicationName: m.name, alerts: [],
        incomplete: ['Not identified'], safetyNotice: 'Medication safety check incomplete – doctor review required.' })) };
    }
    return base(url, options);
  });
  render(<MemoryRouter initialEntries={['/encounter?patient=2']}><Encounter /></MemoryRouter>);
  await act(async () => { jest.advanceTimersByTime(700); });
  expect(await screen.findByText('No clinical warnings')).toBeInTheDocument();
  fireEvent.click(screen.getByLabelText('Type by hand'));
  fireEvent.change(screen.getByLabelText('Medicine name'), { target: { value: 'Zyxomol' } });
  await act(async () => { jest.advanceTimersByTime(700); });
  await waitFor(() => expect(screen.queryByText('No clinical warnings')).not.toBeInTheDocument());
  expect(screen.getAllByText('Medication safety check incomplete – doctor review required.').length).toBeGreaterThan(1); // beside it and in the panel
});

test('suggestions stay suggestions until the doctor accepts, changes or rejects them; the decisions go with the visit', async () => {
  const suggestion = (kind, label, category) => ({ ruleCode: 'SUG-01', ruleVersion: 1, kind, label, category, findings: ['ankle injury'], missing: ['Weight bearing'],
    urgent: kind === 'DIAGNOSIS', context: ['Diabetes is recorded.'], alsoFor: ['SUG-04 Injury'], limitations: 'Adults only.', source: 'Ottawa ankle rules', sourceUrl: 'https://example.org', approvalStatus: 'PENDING' });
  const posted = [];
  const base = api.apiFetch.getMockImplementation();
  api.apiFetch.mockImplementation(async (url, options) => {
    if (url === '/api/dss/suggestions') {
      return { demoMode: true, withheldRules: [], understood: [{ written: 'ankel', meant: 'ankle' }], suggestions: [suggestion('DIAGNOSIS', 'Ankle fracture'), suggestion('INVESTIGATION', 'Ankle X-ray', 'XRAY'), suggestion('INVESTIGATION', 'CT ankle', 'CT')] };
    }
    if (url === '/api/encounters' && options?.method === 'POST') {
      posted.push(options.body);
      return { id: 99, patientId: 2, date: '2026-12-17', complaint: 'Fever', diagnosis: 'x', prescriptions: [] };
    }
    return base(url, options);
  });
  render(<MemoryRouter initialEntries={['/encounter?patient=2']}><Encounter /></MemoryRouter>);
  await act(async () => { jest.advanceTimersByTime(700); });
  const panel = within(await screen.findByRole('region', { name: 'Suggestions to consider' }));
  expect(await panel.findAllByText(/rule not approved yet/)).toHaveLength(1);
  expect(screen.getByText('Nothing requested.')).toBeInTheDocument(); // a suggestion is not a request
  expect(panel.getByText('Read as: “ankel” = ankle')).toBeInTheDocument();
  expect(panel.getAllByText('Emergency – act first')).toHaveLength(1);
  expect(panel.getAllByText(/Diabetes is recorded/)).toHaveLength(1);

  fireEvent.click(panel.getByRole('button', { name: 'Add Ankle fracture as suspected' }));
  fireEvent.click(panel.getByRole('button', { name: 'Edit Ankle X-ray' }));
  fireEvent.change(panel.getByLabelText('Change Ankle X-ray'), { target: { value: 'Ankle X-ray, 2 views' } });
  fireEvent.click(panel.getByRole('button', { name: 'Add' }));
  fireEvent.click(panel.getByRole('button', { name: 'Not needed: CT ankle' }));
  // removed in the list of requests: the suggestion is open again
  fireEvent.click(screen.getByRole('button', { name: 'Remove Ankle X-ray, 2 views' }));
  expect(panel.getByRole('button', { name: 'Request Ankle X-ray' })).toBeInTheDocument();
  fireEvent.click(panel.getByRole('button', { name: 'Edit Ankle X-ray' }));
  fireEvent.change(panel.getByLabelText('Change Ankle X-ray'), { target: { value: 'Ankle X-ray, 2 views' } });
  fireEvent.click(panel.getByRole('button', { name: 'Add' }));
  expect(within(screen.getByRole('list', { name: 'Requested investigations' })).getAllByRole('listitem')).toHaveLength(1);

  fireEvent.click(screen.getByRole('button', { name: 'Fever' }));
  fireEvent.change(document.querySelector('select[name="disposition"]'), { target: { value: 'Treated and discharged' } });
  fireEvent.change(screen.getByLabelText('Classification'), { target: { value: 'Gastrointestinal' } });
  fireEvent.click(screen.getByRole('button', { name: 'Constipation' }));
  fireEvent.click(screen.getByRole('button', { name: 'Save visit' }));
  await act(async () => { jest.advanceTimersByTime(700); });
  const dialog = await screen.findByRole('dialog');
  fireEvent.click(within(dialog).getAllByRole('button').find((b) => /save/i.test(b.textContent)));
  await waitFor(() => expect(posted).toHaveLength(1));
  expect(posted[0].diagnoses).toEqual(['Constipation']);
  expect(posted[0].suspectedDiagnoses).toEqual(['Ankle fracture']);
  expect(posted[0].investigations).toEqual([{ label: 'Ankle X-ray, 2 views', category: 'XRAY' }]);
  expect(posted[0].suggestionDecisions.map((d) => d.decision)).toEqual(['ACCEPTED', 'REJECTED', 'EDITED']);
});
