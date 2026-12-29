import {
  birthDateMessage, birthDateProblem, earliestBirthDate, emailMessage, expiryMessage, isRealDate, measurementsMessage, nameMessage,
  plannedDayMessage, stayMessage, yearsFrom,
} from './plausible';

const TODAY = '2026-12-29'; // the same day and the same cases as the server's PlausibleTests

test.each([
  ['1700-05-01', 'old'], ['1905-12-29', 'old'], ['0026-03-14', 'old'],
  ['2026-12-30', 'future'], ['2126-05-01', 'future'],
  ['2026-02-30', 'date'], ['20266-01-01', 'date'], ['yesterday', 'date'],
  ['1905-12-30', ''], ['1990-05-04', ''], ['2024-02-29', ''], ['2026-12-29', ''], ['', ''],
])('date of birth %s -> "%s"', (born, problem) => {
  expect(birthDateProblem(born, TODAY)).toBe(problem);
});

test('the messages and the earliest day of the date field', () => {
  expect(birthDateMessage('1700-05-01', TODAY)).toBe('Please check the date of birth: nobody is older than 120 years.');
  expect(birthDateMessage('1990-05-04', TODAY)).toBe('');
  const first = earliestBirthDate(TODAY);
  expect(first).toBe('1905-12-30');
  expect(birthDateProblem(first, TODAY)).toBe('');
});

test('real days only, also in leap years', () => {
  expect(['2024-02-29', '2026-12-31'].every(isRealDate)).toBe(true);
  expect(['2026-02-29', '2026-13-01', '2026-00-10', '2026-04-31', '', null].some(isRealDate)).toBe(false);
  expect(yearsFrom('2024-02-29', 1)).toBe('2025-02-28');
});

test.each([
  ['2026-12-20', '2026-12-10', '', /departure date cannot be before/],
  ['1989-12-20', '2026-12-30', '1990-01-01', /before the date of birth/],
  ['1700-12-20', '', '', /check the arrival/],
  ['2126-12-20', '', '', /check the arrival/],
  ['', '2199-01-01', '', /check the departure/],
  ['2026-12-20', '2028-01-05', '', /not longer than one year/],
])('a stay from "%s" to "%s" is refused', (arrival, departure, born, message) => {
  expect(stayMessage(arrival, departure, born, TODAY)).toMatch(message);
});

test.each([['2026-12-20', '2026-12-20'], ['2026-12-20', '2027-12-20'], ['', ''], ['2026-12-20', ''], ['2023-06-01', '2023-06-10']])(
  'a stay from "%s" to "%s" is fine', (arrival, departure) => {
    expect(stayMessage(arrival, departure, '1990-01-01', TODAY)).toBe('');
  });

test('names are written with letters, in every alphabet', () => {
  ["Anna-Maria O'Neil", 'محمد علي', 'Иван Петров', 'Łukasz Żak'].forEach((n) => expect(nameMessage(n)).toBe(''));
  ['12345', 'Anna2', '???', '', '٣٤٥'].forEach((n) => expect(nameMessage(n)).toMatch(/letters/));
});

test('e-mail addresses (optional)', () => {
  ['', 'ola@example.com', 'ola.nowak@mail.example.com'].forEach((e) => expect(emailMessage(e)).toBe(''));
  ['ola', 'ola@example', '@example.com', 'ola nowak@example.com', 'ola@@example.com'].forEach((e) => expect(emailMessage(e)).toMatch(/e-mail/));
});

test('planned visits: today or later, at most one year ahead', () => {
  expect(plannedDayMessage(TODAY, TODAY)).toBe('');
  expect(plannedDayMessage('2027-12-29', TODAY)).toBe('');
  expect(plannedDayMessage('2026-12-28', TODAY)).toMatch(/past/);
  expect(plannedDayMessage('2126-12-29', TODAY)).toMatch(/more than one year/);
  expect(plannedDayMessage('2027-02-30', TODAY)).toMatch(/real date/);
});

test('expiry months of a delivery', () => {
  expect(expiryMessage('2026-12', TODAY)).toBe('');
  expect(expiryMessage('2028-05', TODAY)).toBe('');
  ['2026-11', '1700-05', '2199-05'].forEach((m) => expect(expiryMessage(m, TODAY)).toMatch(/already over or more than ten years/));
  ['', '2027-13', 'May'].forEach((m) => expect(expiryMessage(m, TODAY)).toMatch(/Enter the expiry month/));
});

test.each([
  [{ temperature: '386' }, 'Temperature must be between 30 and 44.'],
  [{ temperature: '-5' }, 'Temperature must be between 30 and 44.'],
  [{ weight: '7200' }, 'Weight must be between 1 and 300.'],
  [{ pulse: '0' }, 'Pulse must be between 20 and 250.'],
  [{ pulse: '72.5' }, 'Pulse must be a whole number.'],
  [{ oxygenSaturation: '101' }, 'Oxygen saturation must be between 50 and 100.'],
  [{ systolic: 'abc' }, 'Upper blood pressure must be between 50 and 260.'],
  [{ systolic: '80', diastolic: '120' }, 'Please check the blood pressure: the upper value must be higher than the lower one.'],
  [{ systolic: '120', diastolic: '80', pulse: '72', temperature: '36.8', weight: '64.5' }, ''],
  [{ systolic: '', temperature: '' }, ''],
])('measurements %j', (form, message) => {
  expect(measurementsMessage(form)).toBe(message);
});
