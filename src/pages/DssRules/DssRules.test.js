import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import DssRules from './DssRules';
import OutbreakSignals from '../Statistics/OutbreakSignals';
import * as api from '../../utils/api';
import * as auth from '../../utils/auth';

jest.mock('../../utils/api', () => ({ apiFetch: jest.fn(), isBackendEnabled: jest.fn() }));
jest.mock('../../utils/auth', () => ({ isDoctor: jest.fn() }));

const rule = (code, evidenceType, approvalStatus = 'PENDING') => ({ code, version: 1, title: `Rule ${code}`, evidenceType,
  approvalStatus, recommendation: 'Advice', sourceTitle: evidenceType === 'NONE' ? 'NICE NG253' : 'RCP NEWS2', sourceStatus: 'RETRIEVED' });

test('demo environment: a plain list of the rules and sources – no approval workflow', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  auth.isDoctor.mockReturnValue(true);
  api.apiFetch.mockResolvedValue({ demoMode: true, approved: 0, pending: 2, rejected: 0, rules: [rule('CDS-01', 'E'), rule('CDS-P01', 'NONE')] });
  render(<DssRules />);
  expect(await screen.findByText(/1 rules – what the decision support checks/)).toBeInTheDocument();
  expect(screen.queryByText(/CDS-P01/)).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument();
  expect(screen.queryByText(/pending/i)).not.toBeInTheDocument();
});

test('real database: the doctor approves a pending rule; a rule without a source cannot be approved', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  auth.isDoctor.mockReturnValue(true);
  api.apiFetch.mockResolvedValue({ demoMode: false, approved: 0, pending: 2, rejected: 0, rules: [rule('CDS-01', 'E'), rule('CDS-P01', 'NONE')] });
  window.prompt = jest.fn(() => 'reviewed');
  render(<DssRules />);
  expect(await screen.findByText(/0 approved · 2 pending physician approval/)).toBeInTheDocument();
  expect(screen.getAllByRole('button', { name: 'Approve' })).toHaveLength(1); // not for CDS-P01 (NONE)
  fireEvent.click(screen.getByRole('button', { name: 'Approve' }));
  await waitFor(() => expect(api.apiFetch).toHaveBeenCalledWith('/api/dss/rules/CDS-01/approve',
    { method: 'POST', body: { version: 1, comment: 'reviewed' } }));
});

test('a nurse sees the rules but cannot approve', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  auth.isDoctor.mockReturnValue(false);
  api.apiFetch.mockResolvedValue({ demoMode: false, approved: 0, pending: 1, rejected: 0, rules: [rule('CDS-01', 'E')] });
  render(<DssRules />);
  expect(await screen.findByText(/CDS-01 v1/)).toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument();
});

test('outbreak signals show the possible cluster with its checklist', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  api.apiFetch.mockResolvedValue({ demoMode: true, asOf: '2026-12-16', windowStart: '2026-12-10', notes: [], withheldRules: [], signals: [
    { alert: { ruleCode: 'SUR-03', severity: 'WARNING', title: 'Possible cluster', message: '3 cases of gastroenteritis.',
      experimental: true, pendingApproval: true }, classification: 'Gastrointestinal', hotel: 'SR', household: null, cases: 3,
      checklist: ['Check common food source'] }] });
  render(<OutbreakSignals />);
  expect(await screen.findByText(/3 cases of gastroenteritis/)).toBeInTheDocument();
  expect(screen.getByText('Check common food source')).toBeInTheDocument();
  expect(screen.getByText(/experimental threshold/)).toBeInTheDocument();
  expect(screen.queryByText(/pending/i)).not.toBeInTheDocument(); // demo: no approval wording

});
