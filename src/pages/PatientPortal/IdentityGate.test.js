import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import IdentityGate, { IDENTITY_TEXT } from './IdentityGate';
import * as roomGuests from '../../utils/roomGuests';

jest.mock('../../utils/roomGuests', () => ({ verifyPin: jest.fn(), setUpPin: jest.fn(), forgotPin: jest.fn() }));

const guest = { stayId: 7, name: 'Nora Lind' };

describe('IdentityGate (G2: personal PIN inside a shared room login)', () => {
  beforeEach(() => jest.clearAllMocks());

  test('the right PIN opens the information', async () => {
    roomGuests.verifyPin.mockResolvedValue({ stayId: 7, readable: [3] });
    const onVerified = jest.fn();
    render(<IdentityGate guest={guest} onVerified={onVerified} />);
    fireEvent.change(screen.getByLabelText('Personal PIN'), { target: { value: '12a34' } });
    fireEvent.click(screen.getByRole('button', { name: 'Show my information' }));
    await waitFor(() => expect(onVerified).toHaveBeenCalledWith({ stayId: 7, readable: [3] }));
    expect(roomGuests.verifyPin).toHaveBeenCalledWith(7, '1234'); // digits only
  });

  test('no PIN yet: the first-time form asks for the check-in details', async () => {
    roomGuests.verifyPin.mockRejectedValue(Object.assign(new Error('No PIN set yet – set your personal PIN first.'), { status: 409 }));
    roomGuests.setUpPin.mockResolvedValue({ stayId: 7, readable: [3] });
    const onVerified = jest.fn();
    render(<IdentityGate guest={guest} onVerified={onVerified} />);
    fireEvent.change(screen.getByLabelText('Personal PIN'), { target: { value: '1234' } });
    fireEvent.click(screen.getByRole('button', { name: 'Show my information' }));
    expect(await screen.findByText('Set your personal PIN')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Code from the reception or e-mail'), { target: { value: 'K7PX2MQA' } });
    fireEvent.change(screen.getByLabelText('Date of birth'), { target: { value: '1977-12-01' } });
    fireEvent.change(screen.getByLabelText('Passport / ID number (or phone number)'), { target: { value: 'SE7712001' } });
    fireEvent.change(screen.getByLabelText('New PIN (4–8 digits)'), { target: { value: '4826' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save PIN' }));
    await waitFor(() => expect(roomGuests.setUpPin).toHaveBeenCalledWith(7, { setupCode: 'K7PX2MQA', dateOfBirth: '1977-12-01', document: 'SE7712001', pin: '4826' }));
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

  test('forgot PIN: a request to the reception with the date of birth and passport, then the code form', async () => {
    roomGuests.forgotPin.mockResolvedValue({ message: 'sent' });
    render(<IdentityGate guest={guest} onVerified={jest.fn()} />);
    fireEvent.click(screen.getByRole('button', { name: 'Forgot your PIN?' }));
    fireEvent.change(screen.getByLabelText('Date of birth'), { target: { value: '1977-12-01' } });
    fireEvent.change(screen.getByLabelText('Passport / ID number (or phone number)'), { target: { value: 'SE7712001' } });
    fireEvent.click(screen.getByRole('button', { name: 'Send request' }));
    await waitFor(() => expect(roomGuests.forgotPin).toHaveBeenCalledWith(7, { dateOfBirth: '1977-12-01', document: 'SE7712001' }));
    expect(await screen.findByText(/When the reception approves it/)).toBeInTheDocument();
    expect(screen.getByLabelText('Code from the reception or e-mail')).toBeInTheDocument();
  });
});
