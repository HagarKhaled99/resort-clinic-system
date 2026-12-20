import { render, screen, fireEvent, within } from '@testing-library/react';
import IntakeReviewList from './IntakeReviewList';
import PatientIntakeForms from './PatientIntakeForms';
import { submitOwnIntake, listIntakeForms } from '../../utils/intakeSelfStore';
import { QUESTION_COUNT } from './intakeRules';
import { apiFetch } from '../../utils/api';

jest.mock('../../utils/api', () => ({ ...jest.requireActual('../../utils/api'), apiFetch: jest.fn() }));

const allNo = () => Object.fromEntries(Array.from({ length: QUESTION_COUNT }, (_, i) => [i, 'no']));

beforeEach(() => {
  localStorage.clear();
  delete process.env.REACT_APP_API_URL; // demo mode
});
afterEach(() => {
  delete process.env.REACT_APP_API_URL;
});

test('the clinic sees every answer the patient filled in, not only the summary', async () => {
  const answers = { ...allNo(), 0: 'yes', 16: 'yes', 23: 'yes' };
  await submitOwnIntake({ patientId: 2, language: 'ru', sex: 'male', answers, details: { 16: 'Орехи' } });
  render(<IntakeReviewList />);
  fireEvent.click(await screen.findByText('Show all answers'));
  const fever = screen.getByText('1. Fever or chills').closest('li');
  expect(within(fever).getByText('Yes')).toBeInTheDocument();
  expect(screen.getByText('2. Cough or sore throat').closest('li')).toHaveTextContent('No');
  expect(screen.getByText(/17\. Do you have a food allergy/).closest('li')).toHaveTextContent('Орехи');
  // demo mode has no translator: the clinic is told
  expect(screen.getByText(/not translated/)).toBeInTheDocument();
});

test('the patient record lists the intake forms, waiting or reviewed', async () => {
  await submitOwnIntake({ patientId: 2, language: 'ru', sex: 'male', answers: { ...allNo(), 14: 'yes' }, details: {} });
  render(<PatientIntakeForms patientId={2} />);
  expect(await screen.findByText(/filled in by the patient · Russian/)).toBeInTheDocument();
  expect(screen.getByText('Waiting for review')).toBeInTheDocument();
  expect(screen.getByText(/15\. Are you allergic to penicillin/).closest('li')).toHaveTextContent('Yes');
});

test('with the backend: the translation is shown with the patient\'s own words', async () => {
  process.env.REACT_APP_API_URL = 'http://localhost:8080';
  apiFetch.mockResolvedValue([{
    id: 5, patientId: 2, language: 'ru', createdAt: '2026-12-12T10:00:00', submittedByPatient: true, verified: true,
    notTranslated: false, answers: { 17: { answer: 'YES', details: 'Nuts', original: 'Орехи' }, 1: { answer: 'NO' } },
  }]);
  const [form] = await listIntakeForms(2);
  expect(apiFetch).toHaveBeenCalledWith('/api/patients/2/intake-forms');
  render(<PatientIntakeForms patientId={2} />);
  const row = (await screen.findByText(/17\. Do you have a food allergy/)).closest('li');
  expect(row).toHaveTextContent('Nuts');
  expect(row).toHaveTextContent('Patient wrote (Russian): Орехи');
  expect(screen.getByText('Reviewed')).toBeInTheDocument();
  expect(form.verified).toBe(true);
});
