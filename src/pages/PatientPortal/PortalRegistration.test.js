import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import PortalRegistration from './PortalRegistration';
import { REGISTRATION_TEXT } from './registrationText';
import * as roomGuests from '../../utils/roomGuests';

jest.mock('../../utils/roomGuests', () => ({ needsIdentity: () => true, registerForCare: jest.fn() }));

const guest = { ref: 'g-7', name: 'Nora Lind' };
const set = (label, value) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
const fill = () => {
  set(/Date of birth/, '1977-12-01');
  set(/Gender/, 'Female');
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

test('a hotel guest fills in the personal part of the paper form; travel company and guide are optional', async () => {
  roomGuests.registerForCare.mockResolvedValue({ patientId: 3, identity: null, codeSent: true });
  render(<PortalRegistration guest={{ ...guest, room: 'SR-7015', hotel: 'Sunrise Resort' }} onRegistered={jest.fn()} />);
  expect(screen.getByLabelText('Room number')).toHaveValue('SR-7015');
  fill();
  set(/^E-mail/, 'nora@example.com');
  save();
  expect(screen.getByRole('alert')).toHaveTextContent('Please fill in the marked fields.');
  ['Phone, with country code *', 'Home address *', 'Date of arrival *', 'Date of departure *'].forEach((label) =>
    expect(screen.getByLabelText(label)).toHaveAttribute('aria-invalid', 'true'));
  expect(roomGuests.registerForCare).not.toHaveBeenCalled();
  set(/^Phone/, '+49 15122334455');
  set(/Home address/, 'Lindenweg 4, Berlin');
  set(/Date of arrival/, '2026-12-25');
  set(/Date of departure/, '2026-12-20');
  save();
  expect(screen.getByRole('alert')).toHaveTextContent('cannot be before the arrival day');
  set(/Date of departure/, '2027-01-05');
  set(/Travel company/, 'Sun Tours');
  save();
  await waitFor(() => expect(roomGuests.registerForCare).toHaveBeenCalledWith(expect.anything(), expect.objectContaining({
    phone: '+49 15122334455', address: 'Lindenweg 4, Berlin', arrivalDate: '2026-12-25', departureDate: '2027-01-05', travelCompany: 'Sun Tours', guidePhone: '',
  })));
});

test('a resort employee is not asked for a trip', () => {
  render(<PortalRegistration guest={{ ...guest, room: '305', hotel: null }} onRegistered={jest.fn()} />);
  expect(screen.getByLabelText(/Home address/)).toBeInTheDocument();
  expect(screen.queryByLabelText(/Date of arrival|Travel company|Tour guide/)).not.toBeInTheDocument();
});

test('every portal language has every text', () => {
  const keys = Object.keys(REGISTRATION_TEXT.en);
  expect(Object.keys(REGISTRATION_TEXT).sort()).toEqual(['ar', 'de', 'en', 'it', 'pl', 'ru']);
  Object.values(REGISTRATION_TEXT).forEach((t) => expect(Object.keys(t)).toEqual(keys));
});

test.each(Object.keys(REGISTRATION_TEXT))('impossible dates and e-mail are refused in the language of the guest (%s)', (lang) => {
  const t = REGISTRATION_TEXT[lang];
  const { container } = render(<PortalRegistration guest={guest} lang={lang} onRegistered={jest.fn()} />);
  const type = (name, value) => fireEvent.change(container.querySelector(`[name="${name}"]`), { target: { value } });
  const send = () => fireEvent.submit(container.querySelector('form'));
  type('gender', 'Female');
  type('nationality', 'German');
  type('passport', 'C7654321');
  type('dateOfBirth', '1700-05-01');
  send();
  expect(screen.getByRole('alert')).toHaveTextContent(t.dobBad);
  expect(container.querySelector('[name="dateOfBirth"]')).toHaveAttribute('aria-invalid', 'true');
  type('dateOfBirth', '1977-12-01');
  type('email', 'nora@example');
  send();
  expect(screen.getByRole('alert')).toHaveTextContent(t.emailBad);
  expect(roomGuests.registerForCare).not.toHaveBeenCalled();
});

test('a stay that ends in 2199 is refused', () => {
  render(<PortalRegistration guest={{ ...guest, room: 'SR-7015', hotel: 'Sunrise Resort' }} onRegistered={jest.fn()} />);
  fill();
  set(/^Phone/, '+49 15122334455');
  set(/Home address/, 'Lindenweg 4, Berlin');
  set(/Date of arrival/, '2026-12-25');
  set(/Date of departure/, '2199-01-01');
  save();
  expect(screen.getByRole('alert')).toHaveTextContent(REGISTRATION_TEXT.en.stayBad);
});
