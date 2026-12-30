import { localISO } from '../../utils/dates';
import { render, screen, fireEvent, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import Encounter from './Encounter';
import { login } from '../../utils/auth';
import { getTotalStock, getStockMovements } from '../../utils/medicationStore';
import { getPatient } from '../../utils/patientStore';
import { getEncountersForPatient } from '../../utils/encounterStore';
import { addFollowUp, getFollowUp, getFollowUpsForPatient } from '../../utils/followUpStore';

const inDays = (n) => {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return localISO(d);
};

function renderAt(url) {
  return render(
    <MemoryRouter initialEntries={[url]}>
      <Encounter />
    </MemoryRouter>
  );
}

const group = (name) => within(screen.getByRole('group', { name }));
/** Chooses values in one of the lists of the form. */
const choose = (list, ...values) => values.forEach((v) => fireEvent.click(group(list).getByRole('button', { name: v })));
const DIAGNOSIS = 'Diagnosis (confirmed by the doctor)';

const pick = (name, value) => fireEvent.change(document.querySelector(`select[name="${name}"]`), { target: { value } });

/** Fills the mandatory parts: a complaint and the management. */
function fillMinimum() {
  choose('Main Complaints', 'Fever');
  pick('disposition', 'Treated and discharged');
}

test('only the main complaint and the management are required', () => {
  renderAt('/encounter?patient=2');
  const save = () => fireEvent.click(screen.getByRole('button', { name: 'Save visit' }));
  save();
  expect(screen.getByText('Choose or add at least one main complaint.')).toBeInTheDocument();
  choose('Main Complaints', 'Fever');
  save();
  expect(screen.getByText('Choose the management.')).toBeInTheDocument();
  pick('disposition', 'Other (specify)');
  save();
  expect(screen.getByText('Write the management.')).toBeInTheDocument();
  pick('disposition', 'Treated and discharged');
  save();
  // nothing chosen is never saved as a real classification or diagnosis
  expect(getEncountersForPatient(2)[0]).toEqual(expect.objectContaining({
    complaint: 'Fever', disposition: 'Treated and discharged', classification: 'Other', diagnosis: '', diagnosisStatus: 'Provisional' }));
});

test.each(['Refused investigation', 'Refused management', 'Refused referral'])('"%s" offers the refusal form to print', (kind) => {
  renderAt('/encounter?patient=2');
  expect(screen.queryByRole('button', { name: 'Print refusal form' })).not.toBeInTheDocument();
  choose('Main Complaints', 'Fever');
  choose('Blood tests', 'Troponin');
  pick('disposition', kind);
  fireEvent.click(screen.getByRole('button', { name: 'Print refusal form' }));
  const paper = screen.getByTitle('Patient refusal form document').getAttribute('srcdoc');
  expect(paper).toContain(getPatient(2).name);
  expect(paper).toContain('Fever');
  expect(paper.includes('Troponin')).toBe(kind === 'Refused investigation');
  expect(screen.getByRole('button', { name: 'Print' })).toBeEnabled();
});

function prescribe(container, medicineName, quantity) {
  const select = screen.getByLabelText('Medicine');
  const option = [...select.options].find((o) => o.textContent.startsWith(medicineName));
  fireEvent.change(select, { target: { value: option.value } });
  fireEvent.change(screen.getByLabelText('Quantity (units)'), { target: { value: String(quantity) } });
}

beforeEach(async () => {
  localStorage.clear();
  sessionStorage.clear();
  await login('doctor', '1234', 'doctor');
});

test('saving a prescription takes the units out of stock (TA comment 7)', () => {
  const { container } = renderAt('/encounter?patient=2');
  const before = getTotalStock(1); // Paracetamol
  fillMinimum(container);
  prescribe(container, 'Paracetamol', 10);
  fireEvent.click(screen.getByRole('button', { name: 'Add medicine' }));
  fireEvent.click(screen.getByRole('button', { name: 'Save visit' }));

  expect(screen.getByText(/visit saved – stock updated/i)).toBeInTheDocument();
  expect(getTotalStock(1)).toBe(before - 10);
  expect(getStockMovements()[0]).toEqual(expect.objectContaining({ type: 'DISPENSED', quantity: -10 }));
  expect(getEncountersForPatient(2)[0].prescriptions[0]).toEqual(
    expect.objectContaining({ name: 'Paracetamol 500mg', quantity: 10 })
  );
});

test('more than the stock cannot be prescribed', () => {
  const { container } = renderAt('/encounter?patient=2');
  prescribe(container, 'Ibuprofen', 9999);
  fireEvent.click(screen.getByRole('button', { name: 'Add medicine' }));
  expect(screen.getByText(/only \d+ units of Ibuprofen/i)).toBeInTheDocument();
});

test('the doctor is warned about an allergy (Anna is allergic to penicillin)', () => {
  const { container } = renderAt('/encounter?patient=1');
  prescribe(container, 'Amoxicillin', 2);
  expect(screen.getByRole('alert')).toHaveTextContent(/penicillin/i);
});

test('the follow-up is saved once, in the shared list, and double booking is refused', () => {
  addFollowUp({ patientId: 4, date: inDays(9), time: '10:00', reason: 'Taken slot' });
  const { container } = renderAt('/encounter?patient=2');
  fillMinimum(container);
  fireEvent.click(screen.getByLabelText('Yes'));
  fireEvent.change(container.querySelector('input[name="followUpDate"]'), { target: { value: inDays(9) } });
  fireEvent.change(container.querySelector('select[name="followUpTime"]'), { target: { value: '10:00' } });
  fireEvent.change(container.querySelector('input[name="followUpReason"]'), { target: { value: 'Throat re-check' } });
  fireEvent.click(screen.getByRole('button', { name: 'Save visit' }));
  expect(screen.getByText(/already booked/i)).toBeInTheDocument();

  fireEvent.change(container.querySelector('select[name="followUpTime"]'), { target: { value: '10:30' } });
  fireEvent.click(screen.getByRole('button', { name: 'Save visit' }));
  const planned = getFollowUpsForPatient(2).find((f) => f.reason === 'Throat re-check');
  expect(planned).toEqual(expect.objectContaining({ source: 'ENCOUNTER', status: 'Upcoming', time: '10:30' }));
});

test('"Start visit" link: saving the encounter completes the follow-up', () => {
  const { container } = renderAt('/encounter?patient=2&followUp=1');
  expect(screen.getByText(/saving this visit marks the follow-up as completed/i)).toBeInTheDocument();
  fillMinimum(container);
  fireEvent.click(screen.getByRole('button', { name: 'Save visit' }));
  expect(getFollowUp(1).status).toBe('Completed');
});

test('a nurse cannot save a visit (instructor feedback: visits are the doctor\'s)', async () => {
  sessionStorage.clear();
  await login('nurse', '1234', 'nurse');
  renderAt('/encounter?patient=2');
  expect(screen.queryByRole('button', { name: 'Save visit' })).not.toBeInTheDocument();
});

test('each part of the form opens and closes with the arrow next to its title', async () => {
  await login('doctor', '1234', 'doctor');
  renderAt('/encounter');
  const toggle = screen.getByRole('button', { name: 'Prescription' });
  expect(toggle).toHaveAttribute('aria-expanded', 'true');
  fireEvent.click(toggle);
  expect(toggle).toHaveAttribute('aria-expanded', 'false');
  expect(screen.queryByRole('button', { name: 'Add medicine' })).not.toBeInTheDocument(); // hidden part

  fireEvent.click(screen.getByRole('button', { name: 'Close all' }));
  expect(screen.getByRole('button', { name: 'Main Complaints' })).toHaveAttribute('aria-expanded', 'false');
  fireEvent.click(screen.getByRole('button', { name: 'Open all' }));
  expect(screen.getByRole('button', { name: 'Add medicine' })).toBeInTheDocument();
});

test('the nurse sees no complaint, examination, diagnosis, treatment or prescription fields', async () => {
  await login('nurse', '1234', 'nurse');
  const { container } = renderAt('/encounter?patient=1');
  expect(screen.queryByRole('group', { name: DIAGNOSIS })).not.toBeInTheDocument();
  expect(screen.queryByText('Investigations requested by the doctor')).not.toBeInTheDocument();
  expect(container.querySelector('select[name="classification"]')).toBeNull();
  expect(screen.queryByRole('button', { name: 'Main Complaints' })).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Add medicine' })).not.toBeInTheDocument();
  // without the clinic server there is nowhere to keep the measurement for the doctor
  expect(screen.getByText(/needs the clinic server/)).toBeInTheDocument();
});

test('several complaints, diagnoses and treatments are saved, and suspected stays apart from confirmed', async () => {
  const { container } = renderAt('/encounter?patient=2');
  expect(screen.queryByText('Diagnosis status')).not.toBeInTheDocument();
  expect(screen.queryByText(/chief complaint/i)).not.toBeInTheDocument();
  choose('Main Complaints', 'Fever', 'Cough');
  pick('disposition', 'Treated and discharged');
  pick('classification', 'Gastrointestinal');
  choose(DIAGNOSIS, 'Gastritis / dyspepsia', 'Constipation');
  add('Suspected diagnoses – suspected diagnosis', 'Pneumonia');
  choose('Treatment', 'Nebulization', 'Oxygen');
  choose('Further Treatment and Instructions', 'Rest');
  choose('Blood tests', 'Troponin');
  fireEvent.change(container.querySelector('select[name="abdomen"]'), { target: { value: 'Lax abdomen with exaggerated intestinal sounds' } });
  fireEvent.click(screen.getByRole('button', { name: 'Save visit' }));

  expect(getEncountersForPatient(2)[0]).toEqual(expect.objectContaining({
    mainComplaints: ['Fever', 'Cough'], diagnoses: ['Gastritis / dyspepsia', 'Constipation'], suspectedDiagnoses: ['Pneumonia'],
    diagnosis: 'Gastritis / dyspepsia; Constipation', diagnosisStatus: 'Confirmed', treatments: ['Nebulization', 'Oxygen'],
    furtherInstructions: ['Rest'], investigations: [{ label: 'Troponin', category: 'LAB_BLOOD' }],
    examination: 'Abdomen: Lax abdomen with exaggerated intestinal sounds',
  }));
});

const add = (label, text) => {
  const input = screen.getByLabelText(label);
  fireEvent.change(input, { target: { value: text } });
  fireEvent.keyDown(input, { key: 'Enter' });
};

test('a value typed under "Other" is offered again, once, and patient details are not kept', async () => {
  const { unmount } = renderAt('/encounter?patient=2');
  add('Main Complaints – other complaint', 'Ear  ache');
  add('Main Complaints – other complaint', 'EAR ACHE');
  add('Main Complaints – other complaint', 'Pain since 12.12.2026 in room 14');
  expect(await screen.findByText(/used for this visit only/i)).toBeInTheDocument();
  expect(group('Main Complaints').getAllByRole('button', { name: /ear ache/i })).toHaveLength(1);
  unmount();
  renderAt('/encounter?patient=1');
  fireEvent.click(group('Main Complaints').getByRole('button', { name: 'Show added by me (1)' })); // folded: the list stays short
  expect(group('Main Complaints').getByRole('button', { name: 'Ear ache' })).toHaveAttribute('aria-pressed', 'false');
  expect(group('Main Complaints').queryByRole('button', { name: /room 14/ })).not.toBeInTheDocument();
});

test('a typed penicillin warns at once, must be justified, and an unknown medicine is never called safe', () => {
  renderAt('/encounter?patient=1'); // Anna: allergic to penicillin
  fillMinimum();
  fireEvent.click(screen.getByLabelText('Type by hand'));
  fireEvent.change(screen.getByLabelText('Medicine name'), { target: { value: 'Zyxomol' } });
  expect(screen.getByText('Medication safety check incomplete – doctor review required.')).toBeInTheDocument();
  fireEvent.change(screen.getByLabelText('Medicine name'), { target: { value: 'Augmentin 625 mg' } });
  expect(screen.getByRole('alert')).toHaveTextContent(/penicillin/i);
  fireEvent.click(screen.getByRole('button', { name: 'Add medicine' }));
  expect(screen.getByText('External pharmacy')).toBeInTheDocument();

  const before = getEncountersForPatient(1).length;
  const moves = getStockMovements().length;
  fireEvent.click(screen.getByRole('button', { name: 'Save visit' }));
  const dialog = within(screen.getByRole('dialog'));
  fireEvent.click(dialog.getByRole('button', { name: /I checked/ }));
  expect(dialog.getByText(/write why you continue/i)).toBeInTheDocument();
  expect(getEncountersForPatient(1)).toHaveLength(before);
  fireEvent.change(dialog.getByRole('textbox'), { target: { value: 'Tolerated last year' } });
  fireEvent.click(dialog.getByRole('button', { name: /I checked/ }));
  expect(getEncountersForPatient(1)).toHaveLength(before + 1);
  expect(getStockMovements()).toHaveLength(moves); // bought outside: the stock does not change
});

test('correcting a visit keeps every field and moves only the difference in the stock', async () => {
  const { container } = renderAt('/encounter?patient=2');
  fillMinimum();
  fireEvent.change(container.querySelector('select[name="chest"]'), { target: { value: 'Wheeze' } });
  fireEvent.change(container.querySelector('select[name="onset"]'), { target: { value: 'Sudden' } });
  const before = getTotalStock(1);
  prescribe(container, 'Paracetamol', 10);
  fireEvent.click(screen.getByRole('button', { name: 'Add medicine' }));
  fireEvent.click(screen.getByRole('button', { name: 'Save visit' }));

  // Ivan's row, not the first one: before 10:00 the demo visits of later today stand above it
  const row = screen.getAllByRole('listitem').find((li) => li.className === 'enc-row' && within(li).queryByText('Ivan Petrov'));
  fireEvent.click(within(row).getByRole('button', { name: 'Correct' }));
  expect(await screen.findByRole('button', { name: 'Save correction' })).toBeInTheDocument();
  expect(container.querySelector('select[name="chest"]')).toHaveValue('Wheeze');
  expect(container.querySelector('select[name="onset"]')).toHaveValue('Sudden');
  fireEvent.click(screen.getByRole('button', { name: 'Edit Paracetamol 500mg' }));
  fireEvent.change(screen.getByLabelText('Quantity (units)'), { target: { value: '4' } });
  fireEvent.click(screen.getByRole('button', { name: 'Save medicine' }));
  const visits = getEncountersForPatient(2).length;
  fireEvent.click(screen.getByRole('button', { name: 'Save correction' }));
  expect(screen.getByText(/visit corrected/i)).toBeInTheDocument();
  expect(getEncountersForPatient(2)).toHaveLength(visits);
  expect(getTotalStock(1)).toBe(before - 4);
});

test('"Other" in management lets the doctor write the detail', async () => {
  const { container } = renderAt('/encounter?patient=1');
  fireEvent.change(container.querySelector('select[name="disposition"]'), { target: { value: 'Other (specify)' } });
  expect(screen.getByLabelText('Management - other')).toBeInTheDocument();
});
