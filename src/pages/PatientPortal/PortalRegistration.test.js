import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import PortalRegistration from './PortalRegistration';
import { REGISTRATION_TEXT } from './registrationText';
import * as roomGuests from '../../utils/roomGuests';

jest.mock('../../utils/roomGuests', () => ({ needsIdentity: () => true, registerForCare: jest.fn() }));

const guest = { ref: 'g-7', name: 'Nora Lind' };
const set = (label, value) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
const fill = () => {
  set(/Date of birth/, '1977-12-01');
  set(/Sex/, 'Female');
  set(/Nationality/, 'German');
  set(/^Passport/, 'C7654321');
};
const save = () => fireEvent.click(screen.getByRole('button', { name: 'Register' }));

beforeEach(() => jest.clearAllMocks());

test('with an e-mail: no PIN here, a verification code is sent', async () => {
  roomGuests.registerForCare.mockResolvedValue({ patientId: 3, identity: null, codeSent: true });
  const onRegistered = jest.fn();
  render(<PortalRegistration guest={guest} onRegistered={onRegistered} />);
  fill();
  expect(screen.getByLabelText(/Choose a personal PIN/)).toBeInTheDocument(); // without an e-mail
  set(/^E-mail/, 'nora@example.com');
  expect(screen.queryByLabelText(/Choose a personal PIN/)).not.toBeInTheDocument();
  save();
  await waitFor(() => expect(onRegistered).toHaveBeenCalledWith(expect.objectContaining({ codeSent: true }), '1977-12-01'));
  expect(roomGuests.registerForCare).toHaveBeenCalledWith(guest, expect.objectContaining({ email: 'nora@example.com', pin: '' }));
});

test('the e-mail cannot be sent: the person chooses the PIN here and is not stuck', async () => {
  roomGuests.registerForCare.mockRejectedValueOnce(Object.assign(new Error('x'), { status: 503 })).mockResolvedValue({ patientId: 3, identity: {} });
  render(<PortalRegistration guest={guest} onRegistered={jest.fn()} />);
  fill();
  set(/^E-mail/, 'nora@example.com');
  save();
  expect(await screen.findByRole('alert')).toHaveTextContent('Please choose your PIN here.');
  set(/Choose a personal PIN/, '4826');
  set('Repeat the PIN', '4826');
  save();
  await waitFor(() => expect(roomGuests.registerForCare).toHaveBeenLastCalledWith(guest, expect.objectContaining({ pin: '4826' })));
});

test('every portal language has every text', () => {
  const keys = Object.keys(REGISTRATION_TEXT.en);
  expect(Object.keys(REGISTRATION_TEXT).sort()).toEqual(['ar', 'de', 'en', 'it', 'pl', 'ru']);
  Object.values(REGISTRATION_TEXT).forEach((t) => expect(Object.keys(t)).toEqual(keys));
});
