import { languageForNationality, withNationality } from './formOptions';

const person = { name: 'Hatem Ali', nationality: '', phone: '', language: '' };

test('the nationality suggests the phone country code and the language', () => {
  expect(withNationality(person, 'Saudi')).toEqual(expect.objectContaining({ phone: '+966 ', language: 'ar' }));
  expect(languageForNationality('Austrian')).toBe('de');
  expect(languageForNationality('Japanese')).toBe('en');
  expect(languageForNationality('Sau')).toBe(''); // still typing
});

test('a typed number and a chosen language are never overwritten; a suggested code follows the nationality', () => {
  // the guest uses a local Egyptian SIM and reads English
  const typed = { ...person, nationality: 'German', phone: '+20 1001234567', language: 'en' };
  expect(withNationality(typed, 'Austrian')).toEqual(expect.objectContaining({ phone: '+20 1001234567', language: 'en' }));
  // only the suggestion was there: it changes with the nationality
  const suggested = withNationality(person, 'German');
  expect(withNationality(suggested, 'Italian')).toEqual(expect.objectContaining({ phone: '+39 ', language: 'it' }));
});
