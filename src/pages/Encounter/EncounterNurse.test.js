import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import Encounter from './Encounter';
import { login } from '../../utils/auth';
import * as api from '../../utils/api';
import { encounterToApi, nurseVitalsToApi, nurseVitalsToForm } from '../../utils/encounterStore';

jest.mock('../../utils/api', () => ({
  ...jest.requireActual('../../utils/api'), apiFetch: jest.fn(), isBackendEnabled: jest.fn(),
}));

// Instructor feedback: the nurse records objective vital signs before the visit; only the doctor interprets them.
const recording = { id: 55, patientId: 1, recordedAt: '2026-12-17T10:32:00', recordedBy: 'Nurse Sara', systolic: 121,
  diastolic: null, pulse: 92, temperature: 37.9, respiratoryRate: 18, spo2: 96, onOxygen: false, consciousness: 'A', weight: null };
let calls;

async function signIn(role) {
  localStorage.clear();
  sessionStorage.clear();
  api.isBackendEnabled.mockReturnValue(false);
  await login(role, '1234', role);
  api.isBackendEnabled.mockReturnValue(true);
  calls = [];
  api.apiFetch.mockImplementation(async (url, options = {}) => {
    calls.push({ url, method: options.method || 'GET', body: options.body });
    if (url === '/api/patients/1/vital-signs/open') return [recording];
    if (url === '/api/patients/1/vital-signs') return { ...recording, id: 56 };
    if (url === '/api/dss/clinical') return { alerts: [], withheldRules: [], demoMode: true, news2: null };
    return [];
  });
}

test('nurse: records measurements only – no decision support, interpretation, diagnosis or visit saving', async () => {
  await signIn('nurse');
  render(<MemoryRouter initialEntries={['/encounter?patient=1']}><Encounter /></MemoryRouter>);

  expect(screen.getByText('Vital signs before the visit (optional)')).toBeInTheDocument();
  expect(screen.queryByRole('region', { name: 'Decision support' })).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Save visit' })).not.toBeInTheDocument();
  expect(screen.queryByText('Classification & diagnosis')).not.toBeInTheDocument();
  expect(screen.queryByText('Treatment & instructions')).not.toBeInTheDocument();
  expect(screen.queryByLabelText(/SpO₂ scale/)).not.toBeInTheDocument();

  fireEvent.change(screen.getByLabelText('Temperature (°C)'), { target: { value: '39.1' } });
  fireEvent.change(screen.getByLabelText('SpO₂ (%)'), { target: { value: '88' } });
  fireEvent.change(screen.getByLabelText('Air or supplemental oxygen'), { target: { value: 'air' } });
  fireEvent.change(screen.getByLabelText(/Level of consciousness/), { target: { value: 'A' } });
  // no interpretation of the values for the nurse
  expect(screen.queryByText('Fever')).not.toBeInTheDocument();
  expect(screen.queryByText('Low oxygen saturation')).not.toBeInTheDocument();

  await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Save vital signs' })); });
  const post = calls.find((c) => c.url === '/api/patients/1/vital-signs');
  expect(post.method).toBe('POST');
  expect(post.body).toEqual(expect.objectContaining({ temperature: 39.1, spo2: 88, onOxygen: false, consciousness: 'A', pulse: null }));
  expect(await screen.findByText(/Vital signs recorded for Anna/)).toBeInTheDocument();
  expect(calls.some((c) => c.url.startsWith('/api/dss'))).toBe(false); // no decision support for the nurse
});

test('nurse: an empty recording is not sent', async () => {
  await signIn('nurse');
  render(<MemoryRouter initialEntries={['/encounter?patient=1']}><Encounter /></MemoryRouter>);
  await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Save vital signs' })); });
  expect(screen.getByText('Enter at least one measurement.')).toBeInTheDocument();
  expect(calls.some((c) => c.method === 'POST')).toBe(false);
});

test('doctor: the nurse\'s measurement fills the visit form for review; "Don\'t use" takes it out again', async () => {
  await signIn('doctor');
  render(<MemoryRouter initialEntries={['/encounter?patient=1']}><Encounter /></MemoryRouter>);

  expect(await screen.findByText(/Measured by Nurse Sara at 10:32 before the visit/)).toBeInTheDocument();
  expect(screen.getByLabelText('Pulse (bpm)')).toHaveValue(92);
  expect(screen.getByLabelText('Temperature (°C)')).toHaveValue(37.9);
  expect(screen.getByLabelText('Air or supplemental oxygen')).toHaveValue('air');
  expect(screen.getByLabelText(/Level of consciousness/)).toHaveValue('A');
  expect(screen.getByRole('button', { name: 'Save visit' })).toBeInTheDocument();

  fireEvent.click(screen.getByRole('button', { name: "Don't use" }));
  await waitFor(() => expect(screen.getByLabelText('Pulse (bpm)')).toHaveValue(null));
  expect(screen.queryByText(/Measured by Nurse Sara/)).not.toBeInTheDocument();
});

test('doctor: changing the patient never carries the vital signs of the first patient over', async () => {
  await signIn('doctor');
  render(<MemoryRouter initialEntries={['/encounter?patient=1']}><Encounter /></MemoryRouter>);
  await screen.findByText(/Measured by Nurse Sara/);
  fireEvent.change(screen.getByLabelText('Weight (kg)'), { target: { value: '72' } }); // typed by the doctor
  fireEvent.click(screen.getByRole('button', { name: 'Change' }));
  expect(screen.getByLabelText('Pulse (bpm)')).toHaveValue(null);
  expect(screen.getByLabelText('Weight (kg)')).toHaveValue(null);
  expect(screen.getByLabelText('Air or supplemental oxygen')).toHaveValue('');
  expect(screen.getByLabelText(/Level of consciousness/)).toHaveValue('');
});

test('the saved visit carries the link to the nurse\'s measurement; mapping keeps values, adds no SpO2 scale', () => {
  const visit = { patientId: 1, complaint: 'Sore throat', classification: 'Respiratory', diagnosis: 'Pharyngitis', vitals: {} };
  expect(encounterToApi(visit, { nurseVitalSignsId: 55 }).nurseVitalSignsId).toBe(55);
  expect(encounterToApi(visit).nurseVitalSignsId).toBeNull();
  expect(nurseVitalsToApi({ oxygenSaturation: '96', oxygen: 'oxygen', consciousness: 'V', spo2Scale: '2' }))
    .toEqual(expect.objectContaining({ spo2: 96, onOxygen: true, consciousness: 'V' }));
  expect(nurseVitalsToApi({ spo2Scale: '2' })).not.toHaveProperty('spo2Scale');
  expect(nurseVitalsToForm(recording)).toEqual({ systolic: '121', pulse: '92', temperature: '37.9', respiratoryRate: '18',
    oxygenSaturation: '96', oxygen: 'air', consciousness: 'A' });
});
