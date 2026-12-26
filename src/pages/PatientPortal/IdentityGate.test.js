import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import IdentityGate, { IDENTITY_TEXT } from './IdentityGate';
import * as roomGuests from '../../utils/roomGuests';

jest.mock('../../utils/roomGuests', () => ({ verifyPin: jest.fn(), setUpPin: jest.fn(), forgotPin: jest.fn() }));

const guest = { ref: 'g-7', name: 'Nora Lind' };

describe('IdentityGate (G2: personal PIN inside a shared room login)', () => {
  beforeEach(() => jest.clearAllMocks());

  test('the right PIN opens the information', async () => {
    roomGuests.verifyPin.mockResolvedValue({ patientId: 3, readable: [3] });
    const onVerified = jest.fn();
    render(<IdentityGate guest={guest} onVerified={onVerified} />);
    fireEvent.change(screen.getByLabelText('Personal PIN'), { target: { value: '12a34' } });
    fireEvent.click(screen.getByRole('button', { name: 'Show my information' }));
    await waitFor(() => expect(onVerified).toHaveBeenCalledWith({ patientId: 3, readable: [3] }));
    expect(roomGuests.verifyPin).toHaveBeenCalledWith('g-7', '1234'); // digits only
  });

  test('no PIN yet: the first-time form asks for the code of the clinic and the date of birth', async () => {
    roomGuests.verifyPin.mockRejectedValue(Object.assign(new Error('No PIN set yet – set your personal PIN first.'), { status: 409 }));
    roomGuests.setUpPin.mockResolvedValue({ patientId: 3, readable: [3] });
    const onVerified = jest.fn();
    render(<IdentityGate guest={guest} onVerified={onVerified} />);
    fireEvent.change(screen.getByLabelText('Personal PIN'), { target: { value: '1234' } });
    fireEvent.click(screen.getByRole('button', { name: 'Show my information' }));
    expect(await screen.findByText('Set your personal PIN')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Verification code'), { target: { value: 'K7PX2MQA' } });
    fireEvent.change(screen.getByLabelText('Date of birth'), { target: { value: '1977-12-01' } });
    fireEvent.change(screen.getByLabelText('New PIN (4–8 digits)'), { target: { value: '4826' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save PIN' }));
    await waitFor(() => expect(roomGuests.setUpPin).toHaveBeenCalledWith('g-7', { code: 'K7PX2MQA', dateOfBirth: '1977-12-01', pin: '4826' }));
    expect(onVerified).toHaveBeenCalled();
  });

  test('a wrong PIN shows the message and opens nothing', async () => {
    roomGuests.verifyPin.mockRejectedValue(Object.assign(new Error('Wrong PIN.'), { status: 401 }));
    const onVerified = jest.fn();
    render(<IdentityGate guest={guest} onVerified={onVerified} />);
    fireEvent.change(screen.getByLabelText('Personal PIN'), { target: { value: '0000' } });
    fireEvent.click(screen.getByRole('button', { name: 'Show my information' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Wrong PIN.');
    expect(onVerified).not.toHaveBeenCalled();
  });

  test('every portal language has every text', () => {
    const keys = Object.keys(IDENTITY_TEXT.en);
    expect(Object.keys(IDENTITY_TEXT).sort()).toEqual(['ar', 'de', 'en', 'it', 'pl', 'ru']);
    Object.values(IDENTITY_TEXT).forEach((t) => expect(Object.keys(t)).toEqual(keys));
  });

  test('forgot PIN: a code by e-mail with the date of birth, then the code form', async () => {
    roomGuests.forgotPin.mockResolvedValue({ message: 'sent' });
    render(<IdentityGate guest={guest} onVerified={jest.fn()} />);
    fireEvent.click(screen.getByRole('button', { name: 'Forgot your PIN?' }));
    fireEvent.change(screen.getByLabelText('Date of birth'), { target: { value: '1977-12-01' } });
    fireEvent.click(screen.getByRole('button', { name: 'Send code' }));
    await waitFor(() => expect(roomGuests.forgotPin).toHaveBeenCalledWith('g-7', { dateOfBirth: '1977-12-01' }));
    expect(await screen.findByText(/one-time code is on its way/)).toBeInTheDocument();
    expect(screen.getByLabelText('Verification code')).toBeInTheDocument();
  });

  test('right after registering: the code is in the e-mail, only code and PIN are left to enter', async () => {
    roomGuests.setUpPin.mockResolvedValue({ patientId: 3, readable: [3] });
    render(<IdentityGate guest={{ ...guest, pinSet: false }} codeSent={{ dateOfBirth: '1977-12-01' }} onVerified={jest.fn()} />);
    expect(screen.getByRole('status')).toHaveTextContent(/verification code to your e-mail/);
    fireEvent.change(screen.getByLabelText('Verification code'), { target: { value: 'K7PX2MQA' } });
    fireEvent.change(screen.getByLabelText('New PIN (4–8 digits)'), { target: { value: '4826' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save PIN' }));
    await waitFor(() => expect(roomGuests.setUpPin).toHaveBeenCalledWith('g-7', { code: 'K7PX2MQA', dateOfBirth: '1977-12-01', pin: '4826' }));
  });

  test('registered at the clinic desk without a PIN: the code comes by e-mail, no visit needed', () => {
    render(<IdentityGate guest={{ ...guest, pinSet: false }} onVerified={jest.fn()} />);
    fireEvent.click(screen.getByRole('button', { name: 'Send a verification code to my e-mail' }));
    expect(screen.getByRole('button', { name: 'Send code' })).toBeInTheDocument();
  });
});
