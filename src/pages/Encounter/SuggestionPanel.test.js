import { useState } from 'react';
import { act, fireEvent, render, screen, within } from '@testing-library/react';
import SuggestionPanel, { toCards, unknownLines } from './SuggestionPanel';
import * as api from '../../utils/api';

jest.mock('../../utils/api', () => ({ apiFetch: jest.fn(), isBackendEnabled: jest.fn(() => true) }));

const item = (ruleCode, kind, label, more = {}) => ({ ruleCode, ruleVersion: 1, kind, label, category: kind === 'DIAGNOSIS' ? null : 'LAB_BLOOD',
  findings: ['cough'], missing: ['SpO2 recorded?'], context: [], alsoFor: [], urgent: false, noRoutineTests: false, limitations: 'Limits.',
  source: 'Source', sourceUrl: 'https://example.org', approvalStatus: 'PENDING', ...more });
const suggestions = [
  item('SUG-08', 'DIAGNOSIS', 'Pneumonia', { findings: ['cough', 'crackles'], absent: ['no chest pain'] }),
  item('SUG-08', 'INVESTIGATION', 'Complete blood count (CBC)', { alsoFor: ['SUG-10 Chest pain'] }),
  item('SUG-08', 'INVESTIGATION', 'Chest X-ray', { category: 'XRAY', purpose: 'Shows the lungs and heart.' }),
  item('SUG-11', 'DIAGNOSIS', 'Urinary tract infection', { findings: ['burning'], alsoFor: ['SUG-30 Bladder infection'] }),
  item('SUG-30', 'INVESTIGATION', 'Urinalysis', { category: 'LAB_URINE' }),
  item('SUG-10', 'DIAGNOSIS', 'Acute coronary syndrome', { findings: ['chest pain'], urgent: true, action: 'Call the ambulance now.' }),
  item('SUG-10', 'INVESTIGATION', 'CT head', { category: 'CT' }),
  item('SUG-10', 'INVESTIGATION', 'ECG', { category: 'OTHER' }),
];

beforeEach(() => {
  jest.useFakeTimers();
  api.isBackendEnabled.mockReturnValue(true);
  api.apiFetch.mockResolvedValue({ demoMode: true, withheldRules: [], understood: [], suggestions });
});
afterEach(() => jest.useRealTimers());

function Host({ requested }) {
  const [decisions, setDecisions] = useState([]);
  return <SuggestionPanel requested={requested} patientId="1" findings={['Cough']} vitalSigns={null} decisions={decisions}
    onDecide={(s, d) => setDecisions((all) => [...all, d])} onUndo={(s, d) => setDecisions((all) => all.filter((x) => x.id !== d.id))} />;
}
const cardOf = (name) => within(screen.getByRole('heading', { name }).closest('li'));
const open = async (requested) => { render(<Host requested={requested} />); await act(async () => { jest.advanceTimersByTime(700); }); };

test('one card per problem with its own tests: emergencies first, then the order of the rules', () => {
  expect(toCards(suggestions).map((c) => [c.problem.label, c.tests.map((t) => t.label)])).toEqual([
    ['Acute coronary syndrome', ['Complete blood count (CBC)', 'CT head', 'ECG']],
    ['Pneumonia', ['Complete blood count (CBC)', 'Chest X-ray']],
    ['Urinary tract infection', ['Urinalysis']], // the test of a second rule for the same problem
  ]);
});

test('the card says what fits, what does not, what is unknown – and never counts signs', async () => {
  await open();
  expect(screen.getByText('3 possible problems to consider')).toBeInTheDocument();
  expect(cardOf('Pneumonia').getByText('Matching clinical findings')).toBeInTheDocument();
  expect(cardOf('Pneumonia').getByText('✗ no chest pain')).toBeInTheDocument();
  expect(cardOf('Pneumonia').getByText('Not known yet – please check')).toBeInTheDocument();
  expect(cardOf('Pneumonia').getByText(/Shows the lungs/)).toBeInTheDocument();
  expect(screen.queryByText(/signs? point|sign so far/)).not.toBeInTheDocument();
  expect(cardOf('Pneumonia').getByText('✓ crackles')).toBeInTheDocument();
  const act = cardOf('Acute coronary syndrome').getByText('Call the ambulance now.');
  expect(act.closest('details')).toBeNull(); // never hidden
  expect(cardOf('Acute coronary syndrome').getByText('CT head').closest('li')).toHaveTextContent('hospital only');
});

test('unknown values are one short line per kind', () => {
  expect(unknownLines(['Not recorded: ketones', 'Not recorded: blood pH', 'Not written: diabetes', 'Insulin missed?']))
    .toEqual(['Not measured: ketones, blood pH', 'Not written: diabetes', 'Insulin missed?']);
});

test('request all, not likely and undo', async () => {
  await open();
  fireEvent.click(screen.getByRole('button', { name: 'Request all tests for Pneumonia' }));
  expect(screen.queryByText(/✓ Requested/)).not.toBeInTheDocument(); // the doctor confirms first
  fireEvent.click(screen.getByRole('button', { name: 'Cancel' }));
  expect(screen.queryByText(/✓ Requested/)).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Request all tests for Pneumonia' }));
  expect(cardOf('Pneumonia').getByText('Request 2 tests? Complete blood count (CBC), Chest X-ray')).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Yes, request' }));
  expect(cardOf('Pneumonia').getAllByText(/✓ Requested/)).toHaveLength(2);
  expect(cardOf('Acute coronary syndrome').getAllByText(/✓ Requested/)).toHaveLength(1); // the shared test
  fireEvent.click(screen.getByRole('button', { name: 'Not likely: Urinary tract infection' }));
  expect(screen.queryByRole('heading', { name: 'Urinary tract infection' })).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Undo Urinary tract infection' }));
  expect(screen.getByRole('heading', { name: 'Urinary tract infection' })).toBeInTheDocument();
});

test('a test that is already in the visit is shown as requested, not offered again', async () => {
  await open([{ kind: 'INVESTIGATION', label: 'chest x-ray' }]);
  expect(screen.queryByRole('button', { name: 'Request Chest X-ray' })).not.toBeInTheDocument();
  expect(cardOf('Pneumonia').getAllByText('✓ Requested')).toHaveLength(1);
});

test('edit and not needed', async () => {
  await open();
  fireEvent.click(screen.getByRole('button', { name: 'Edit Chest X-ray' }));
  fireEvent.change(screen.getByLabelText('Change Chest X-ray'), { target: { value: 'Chest X-ray, two views' } });
  fireEvent.click(screen.getByRole('button', { name: 'Add' }));
  expect(cardOf('Pneumonia').getByText('Chest X-ray, two views').closest('li')).toHaveTextContent('✓ Requested');
  fireEvent.click(screen.getByRole('button', { name: 'Not needed: ECG' }));
  expect(cardOf('Acute coronary syndrome').getByText('ECG').closest('li')).toHaveTextContent('Not needed');
});
