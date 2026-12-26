import { useState } from 'react';
import { act, fireEvent, render, screen, within } from '@testing-library/react';
import SuggestionPanel, { toCards } from './SuggestionPanel';
import * as api from '../../utils/api';

jest.mock('../../utils/api', () => ({ apiFetch: jest.fn(), isBackendEnabled: jest.fn(() => true) }));

const item = (ruleCode, kind, label, more = {}) => ({ ruleCode, ruleVersion: 1, kind, label, category: kind === 'DIAGNOSIS' ? null : 'LAB_BLOOD',
  findings: ['cough'], missing: ['SpO2 recorded?'], context: [], alsoFor: [], urgent: false, noRoutineTests: false, limitations: 'Limits.',
  source: 'Source', sourceUrl: 'https://example.org', approvalStatus: 'PENDING', ...more });
const suggestions = [
  item('SUG-08', 'DIAGNOSIS', 'Pneumonia', { findings: ['cough', 'crackles'] }),
  item('SUG-08', 'INVESTIGATION', 'Complete blood count (CBC)', { alsoFor: ['SUG-10 Chest pain'] }),
  item('SUG-08', 'INVESTIGATION', 'Chest X-ray', { category: 'XRAY' }),
  item('SUG-11', 'DIAGNOSIS', 'Urinary tract infection', { findings: ['burning'], alsoFor: ['SUG-30 Bladder infection'] }),
  item('SUG-30', 'INVESTIGATION', 'Urinalysis', { category: 'LAB_URINE' }),
  item('SUG-10', 'DIAGNOSIS', 'Acute coronary syndrome', { findings: ['chest pain'], urgent: true, limitations: 'Call the ambulance first.' }),
  item('SUG-10', 'INVESTIGATION', 'ECG', { category: 'OTHER' }),
];

beforeEach(() => {
  jest.useFakeTimers();
  api.isBackendEnabled.mockReturnValue(true);
  api.apiFetch.mockResolvedValue({ demoMode: true, withheldRules: [], understood: [], suggestions });
});
afterEach(() => jest.useRealTimers());

function Host() {
  const [decisions, setDecisions] = useState([]);
  return <SuggestionPanel patientId="1" findings={['Cough']} vitalSigns={null} decisions={decisions}
    onDecide={(s, d) => setDecisions((all) => [...all, d])} onUndo={(s, d) => setDecisions((all) => all.filter((x) => x.id !== d.id))} />;
}
const cardOf = (name) => within(screen.getByRole('heading', { name }).closest('li'));
const open = async () => { render(<Host />); await act(async () => { jest.advanceTimersByTime(700); }); };

test('one card per problem with its own tests: emergencies first, then the most signs', () => {
  expect(toCards(suggestions).map((c) => [c.problem.label, c.tests.map((t) => t.label)])).toEqual([
    ['Acute coronary syndrome', ['Complete blood count (CBC)', 'ECG']],
    ['Pneumonia', ['Complete blood count (CBC)', 'Chest X-ray']],
    ['Urinary tract infection', ['Urinalysis']], // the test of a second rule for the same problem
  ]);
});

test('the card says why, how sure and what is still to check', async () => {
  await open();
  expect(screen.getByText('3 possible problems to consider')).toBeInTheDocument();
  expect(cardOf('Pneumonia').getByText(/2 signs point to it/)).toBeInTheDocument();
  expect(cardOf('Pneumonia').getByText('✓ crackles')).toBeInTheDocument();
  expect(cardOf('Acute coronary syndrome').getByText(/only 1 sign so far/)).toBeInTheDocument();
  expect(cardOf('Acute coronary syndrome').getByText('Check these to be more sure')).toBeInTheDocument();
  expect(cardOf('Acute coronary syndrome').getByText('Call the ambulance first.')).toBeInTheDocument();
});

test('request all, not likely and undo', async () => {
  await open();
  fireEvent.click(screen.getByRole('button', { name: 'Request all tests for Pneumonia' }));
  expect(cardOf('Pneumonia').getAllByText(/✓ Requested/)).toHaveLength(2);
  expect(cardOf('Acute coronary syndrome').getAllByText(/✓ Requested/)).toHaveLength(1); // the shared test
  fireEvent.click(screen.getByRole('button', { name: 'Not likely: Urinary tract infection' }));
  expect(screen.queryByRole('heading', { name: 'Urinary tract infection' })).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Undo Urinary tract infection' }));
  expect(screen.getByRole('heading', { name: 'Urinary tract infection' })).toBeInTheDocument();
});
