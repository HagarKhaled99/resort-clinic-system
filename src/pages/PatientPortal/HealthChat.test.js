import { useState } from 'react';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import HealthChat from './HealthChat';
import { HEALTH_CHAT_TEXT } from './healthChatText';
import { askHealthQuestion, chatAvailable, getHealthChatStatus } from '../../utils/healthChatApi';

jest.mock('../../utils/healthChatApi', () => ({
  ...jest.requireActual('../../utils/healthChatApi'),
  chatAvailable: jest.fn(() => true),
  askHealthQuestion: jest.fn(),
  getHealthChatStatus: jest.fn(),
}));

function Chat({ lang = 'en', onBook = () => {}, onEmergency = () => {} }) {
  const [messages, setMessages] = useState([]);
  return (
    <HealthChat text={HEALTH_CHAT_TEXT[lang]} lang={lang} messages={messages} setMessages={setMessages}
                onBook={onBook} onEmergency={onEmergency} bookLabel="Book an appointment" emergencyLabel="Report an emergency" />
  );
}

beforeEach(() => {
  chatAvailable.mockReturnValue(true);
  getHealthChatStatus.mockResolvedValue({ ready: true, sources: [
    { name: 'MedlinePlus health topics', publisher: 'U.S. National Library of Medicine (NIH)', url: 'https://medlineplus.gov/' }] });
  askHealthQuestion.mockReset();
});

test('the answer is shown with its sources as links', async () => {
  askHealthQuestion.mockResolvedValue({
    status: 'answered', answer: '- Cool the skin with water.', urgency: 'none',
    sources: [{ title: 'MedlinePlus – Sun Exposure', publisher: 'U.S. National Library of Medicine (NIH)', section: 'Summary',
      url: 'https://medlineplus.gov/sunexposure.html' }],
  });
  render(<Chat />);
  expect(await screen.findByRole('link', { name: 'MedlinePlus health topics' })).toBeInTheDocument();

  await userEvent.type(screen.getByLabelText('Type your question…'), 'How do I treat sunburn?');
  await userEvent.click(screen.getByRole('button', { name: 'Ask' }));

  expect(await screen.findByText('- Cool the skin with water.')).toBeInTheDocument();
  expect(screen.getByRole('link', { name: 'MedlinePlus – Sun Exposure' })).toHaveAttribute('href', 'https://medlineplus.gov/sunexposure.html');
  expect(askHealthQuestion).toHaveBeenCalledWith({ question: 'How do I treat sunburn?', language: 'en', history: [] });
});

test('a follow-up question sends the earlier conversation', async () => {
  askHealthQuestion.mockResolvedValueOnce({ status: 'answered', answer: 'Rinse with seawater.', urgency: 'none', sources: [] })
    .mockResolvedValueOnce({ status: 'answered', answer: 'The same for children.', urgency: 'none', sources: [] });
  render(<Chat />);
  await userEvent.click(screen.getByRole('button', { name: 'What should I do after a jellyfish sting?' }));
  await screen.findByText('Rinse with seawater.');
  await userEvent.type(screen.getByLabelText('Type your question…'), 'And for a child?{enter}');

  await screen.findByText('The same for children.');
  expect(askHealthQuestion).toHaveBeenLastCalledWith({ question: 'And for a child?', language: 'en', history: [
    { role: 'user', text: 'What should I do after a jellyfish sting?' }, { role: 'assistant', text: 'Rinse with seawater.' }] });
});

test('warning signs show the emergency button', async () => {
  const onEmergency = jest.fn();
  askHealthQuestion.mockResolvedValue({ status: 'answered', answer: 'Call the doctor now. Start CPR.', urgency: 'emergency', sources: [] });
  render(<Chat onEmergency={onEmergency} />);
  await userEvent.type(screen.getByLabelText('Type your question…'), 'My husband is not breathing{enter}');

  const alert = await screen.findByRole('alert');
  expect(alert).toHaveTextContent('This may be an emergency');
  await userEvent.click(alert.querySelector('button'));
  expect(onEmergency).toHaveBeenCalled();
});

test('not found and medicine questions get the fixed text in the guest\'s language and the booking button', async () => {
  const onBook = jest.fn();
  askHealthQuestion.mockResolvedValueOnce({ status: 'not_found', answer: null, urgency: 'none', sources: [] })
    .mockResolvedValueOnce({ status: 'needs_doctor', answer: null, urgency: 'clinic', sources: [] });
  render(<Chat lang="de" onBook={onBook} />);
  await userEvent.type(screen.getByLabelText('Ihre Frage…'), 'Bestes Restaurant?{enter}');
  expect(await screen.findByText(HEALTH_CHAT_TEXT.de.notFound)).toBeInTheDocument();
  await userEvent.type(screen.getByLabelText('Ihre Frage…'), 'Wie viel Ibuprofen?{enter}');
  expect(await screen.findByText(HEALTH_CHAT_TEXT.de.needsDoctor)).toBeInTheDocument();

  await userEvent.click(screen.getAllByRole('button', { name: /Book an appointment/ })[0]);
  expect(onBook).toHaveBeenCalled();
});

test('too many questions or a busy AI are explained', async () => {
  askHealthQuestion.mockRejectedValueOnce(Object.assign(new Error('limit'), { status: 429 }))
    .mockRejectedValueOnce(Object.assign(new Error('busy'), { status: 503 }));
  render(<Chat />);
  await userEvent.type(screen.getByLabelText('Type your question…'), 'Sunburn?{enter}');
  expect(await screen.findByText(HEALTH_CHAT_TEXT.en.tooMany)).toBeInTheDocument();
  await userEvent.type(screen.getByLabelText('Type your question…'), 'Sunburn?{enter}');
  expect(await screen.findByText(HEALTH_CHAT_TEXT.en.busy)).toBeInTheDocument();
});

test('every language has every text', () => {
  const keys = Object.keys(HEALTH_CHAT_TEXT.en).sort();
  Object.entries(HEALTH_CHAT_TEXT).forEach(([, t]) => {
    expect(Object.keys(t).sort()).toEqual(keys);
    expect(t.suggestions).toHaveLength(3);
  });
  expect(Object.keys(HEALTH_CHAT_TEXT).sort()).toEqual(['ar', 'de', 'en', 'it', 'pl', 'ru']);
});

test('without the clinic server the chat explains it is not available', () => {
  chatAvailable.mockReturnValue(false);
  render(<Chat />);
  expect(screen.getByText(HEALTH_CHAT_TEXT.en.offline)).toBeInTheDocument();
});

test('an answer is shown as a summary, numbered steps and warning signs', async () => {
  askHealthQuestion.mockResolvedValue({
    status: 'answered', summary: 'Cool the burn quickly.', answer: '…', urgency: 'clinic',
    steps: ['Hold it under cool running water for 20 minutes.', 'Remove rings near the burn.'],
    warnings: ['The burn is larger than your hand.'], sources: [],
  });
  render(<Chat />);
  await userEvent.type(screen.getByLabelText('Type your question…'), 'I burned my hand{enter}');

  expect(await screen.findByText('Cool the burn quickly.')).toBeInTheDocument();
  expect(screen.getByRole('heading', { name: 'What to do' })).toBeInTheDocument();
  const steps = screen.getAllByRole('listitem').map((li) => li.textContent);
  expect(steps).toEqual(expect.arrayContaining(['1Hold it under cool running water for 20 minutes.', '2Remove rings near the burn.',
    'The burn is larger than your hand.']));
  expect(screen.getByRole('heading', { name: /Get help if/ })).toBeInTheDocument();
  expect(screen.getByText('The clinic doctor can check this for you.')).toBeInTheDocument();
});
