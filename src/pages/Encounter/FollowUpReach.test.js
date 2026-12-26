import { render, screen } from '@testing-library/react';
import FollowUpReach, { followUpReach } from './FollowUpReach';
import { localISOInDays } from '../../utils/dates';

const anna = { id: 1, name: 'Anna Müller', patientType: 'Guest', departureDate: '2026-12-20' }; // the day she told the clinic
const connected = { active: true, room: 'SR-214', pinSet: true };

test('a patient with a portal login sees the follow-up there', () => {
  expect(followUpReach(anna, connected, '2026-12-18')).toEqual({ kind: 'success', text: expect.stringMatching(/room login SR-214/) });
});

test('a follow-up after the departure day is a warning', () => {
  expect(followUpReach(anna, connected, '2026-12-21')).toEqual({ kind: 'warning', text: expect.stringMatching(/leaves on 2026-12-20/) });
});

test('without a connected login the staff tell the patient', () => {
  expect(followUpReach(anna, { active: false }, '2026-12-18').text).toMatch(/not connected with a portal login/);
  expect(followUpReach({ ...anna, patientType: 'Non-guest' }, null, '').text).toMatch(/in person or by phone/);
});

test('on the visit form (demo data: Anna registered with the login of SR-214)', async () => {
  localStorage.clear();
  render(<FollowUpReach patient={{ ...anna, departureDate: '' }} date={localISOInDays(2)} />);
  expect(await screen.findByRole('note')).toHaveTextContent(/Anna sees this follow-up in the portal \(room login SR-214\)/);
});
