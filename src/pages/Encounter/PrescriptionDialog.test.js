import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import PrescriptionDialog from './PrescriptionDialog';
import * as api from '../../utils/api';

jest.mock('../../utils/api', () => ({ ...jest.requireActual('../../utils/api'), apiFetch: jest.fn(), fetchFile: jest.fn() }));

let calls;
let issued;
const setup = (preview = {}) => {
  calls = [];
  issued = [];
  api.fetchFile.mockResolvedValue('<p>issued</p>');
  api.apiFetch.mockImplementation(async (url, options = {}) => {
    if (options.method === 'POST') calls.push({ url, body: options.body });
    if (url === '/api/doctor/profile') return { doctorName: 'Dr. Demo' };
    if (url === '/api/encounters/5/prescription' && options.method === 'POST') {
      issued = [{ id: 8, number: 'RX-5', revision: 1, status: 'FINAL', visitRevision: 2, issuedAt: '2026-12-26T10:00:00', timesSent: 0 }];
      return issued[0];
    }
    if (url === '/api/issued-prescriptions/8/send') {
      issued = [{ ...issued[0], sentAt: '2026-12-26T10:01:00', timesSent: issued[0].timesSent + 1 }];
      return issued[0];
    }
    return { html: '<p>preview</p>', visitRevision: 2, openAlerts: [], incomplete: [], problems: [], issued, ...preview };
  });
  render(<PrescriptionDialog encounterId={5} onClose={() => {}} />);
};

test('preview, review, generate, then send: nothing reaches the patient before "Send to Patient"', async () => {
  setup();
  const generate = await screen.findByRole('button', { name: 'Generate Prescription' });
  expect(generate).toBeDisabled();
  expect(screen.queryByRole('button', { name: 'Send to Patient' })).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole('checkbox', { name: /I reviewed this prescription/ }));
  fireEvent.click(generate);
  const send = await screen.findByRole('button', { name: 'Send to Patient' });
  expect(screen.getByText(/does not see it until you send it/)).toBeInTheDocument();
  expect(calls).toEqual([{ url: '/api/encounters/5/prescription', body: { visitRevision: 2, confirmed: true, reason: null, acknowledgedAlerts: [] } }]);
  fireEvent.click(send);
  expect(await screen.findByRole('button', { name: 'Send again' })).toBeInTheDocument();
  expect(calls.filter((c) => c.url.endsWith('/send'))).toHaveLength(1);
});

test('a critical warning needs a written reason, and an incomplete check is shown', async () => {
  const notice = 'Medication safety check incomplete – doctor review required.';
  setup({ openAlerts: [{ ruleCode: 'ALLERGY', subject: 'Augmentin', severity: 'CRITICAL', title: 'Allergy conflict', message: 'Penicillin allergy' }], incomplete: [notice] });
  const generate = await screen.findByRole('button', { name: 'Generate Prescription' });
  expect(screen.getByText(notice)).toBeInTheDocument();
  fireEvent.click(screen.getByRole('checkbox'));
  expect(generate).toBeDisabled();
  fireEvent.change(screen.getByLabelText(/Reason for continuing/), { target: { value: 'Tolerated before' } });
  fireEvent.click(generate);
  await waitFor(() => expect(calls).toHaveLength(1));
  expect(calls[0].body.acknowledgedAlerts).toEqual([{ ruleCode: 'ALLERGY', subject: 'Augmentin', reason: 'Tolerated before' }]);
  expect(await screen.findByRole('button', { name: 'Send to Patient' })).toBeInTheDocument();
});

test('a visit that is not complete cannot be issued', async () => {
  setup({ problems: ['Confirm a diagnosis first.'] });
  const generate = await screen.findByRole('button', { name: 'Generate Prescription' });
  fireEvent.click(screen.getByRole('checkbox'));
  expect(generate).toBeDisabled();
  expect(screen.getByText('Confirm a diagnosis first.')).toBeInTheDocument();
});
